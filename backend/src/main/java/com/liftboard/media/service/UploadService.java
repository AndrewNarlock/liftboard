package com.liftboard.media.service;

import com.liftboard.common.error.ApiException;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.common.error.FieldViolation;
import com.liftboard.common.id.Ids;
import com.liftboard.common.ratelimit.RateLimit;
import com.liftboard.common.ratelimit.RateLimiter;
import com.liftboard.media.domain.AvatarImage;
import com.liftboard.media.domain.InvalidImageException;
import com.liftboard.media.domain.MediaUpload;
import com.liftboard.media.domain.UploadPurpose;
import com.liftboard.media.repository.MediaUploadRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Hands out pre-signed upload URLs and turns finished uploads into checked media files.
 *
 * <p>Flow for an avatar: the app asks {@link #createUpload} for a URL, uploads the file straight
 * to the quarantine bucket, then asks the users feature to set it as the avatar, which calls
 * {@link #finishAvatar}. Only the user who requested the upload can finish it.
 */
@Service
public class UploadService {

    private static final Logger log = LoggerFactory.getLogger(UploadService.class);

    /** Twenty upload URLs per user per hour is plenty. */
    static final RateLimit UPLOADS_PER_USER = new RateLimit("media-upload-user", 20, Duration.ofHours(1));

    private final MediaUploadRepository uploads;
    private final ObjectStorage storage;
    private final MediaProperties properties;
    private final RateLimiter rateLimiter;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param uploads upload records
     * @param storage where files live
     * @param properties media settings
     * @param rateLimiter limits how often a user can ask for URLs
     * @param clock the application clock
     */
    public UploadService(MediaUploadRepository uploads, ObjectStorage storage, MediaProperties properties,
            RateLimiter rateLimiter, Clock clock) {
        this.uploads = uploads;
        this.storage = storage;
        this.properties = properties;
        this.rateLimiter = rateLimiter;
        this.clock = clock;
    }

    /**
     * Creates a pending upload and its pre-signed URL.
     *
     * @param userId the caller
     * @param purpose what the file is for
     * @param contentType the type the caller will upload
     * @param sizeBytes the exact size the caller will upload
     * @return the upload id and how to send the file
     * @throws ApiException with {@code VALIDATION_FAILED} for a type or size the purpose does not accept;
     *     {@code FORBIDDEN} for profile pictures while they are switched off
     */
    @Transactional
    public UploadTicket createUpload(UUID userId, UploadPurpose purpose, String contentType, long sizeBytes) {
        Objects.requireNonNull(purpose, "purpose");
        requireEnabled(purpose);
        rateLimiter.consume(UPLOADS_PER_USER, userId.toString());
        if (!purpose.accepts(contentType)) {
            throw invalid("contentType", "must be image/jpeg or image/png");
        }
        if (sizeBytes <= 0 || sizeBytes > purpose.maxBytes()) {
            throw invalid("sizeBytes", "must be between 1 and " + purpose.maxBytes() + " bytes");
        }
        Instant now = clock.instant();
        UUID id = Ids.newId(clock);
        String key = "uploads/" + id;
        Duration ttl = properties.uploadUrlTtl();
        MediaUpload upload = uploads.save(new MediaUpload(id, userId, purpose, key, contentType, (int) sizeBytes,
                now, now.plus(ttl)));
        PresignedUpload presigned = storage.presignUpload(StorageArea.QUARANTINE, key, contentType, sizeBytes, ttl);
        return new UploadTicket(upload.id(), presigned);
    }

    /**
     * Checks an uploaded avatar, re-encodes it and stores the result in the media bucket.
     *
     * @param userId the caller; must be the user who requested the upload
     * @param uploadId the upload to finish
     * @return the storage key of the new avatar in the media bucket
     * @throws ApiException {@code NOT_FOUND} if there is no such pending upload for this caller
     *     (another user's upload looks exactly like a missing one); {@code VALIDATION_FAILED} if the
     *     file never arrived or is not an acceptable image; {@code FORBIDDEN} while profile pictures
     *     are switched off
     */
    @Transactional(noRollbackFor = ApiException.class)
    public String finishAvatar(UUID userId, UUID uploadId) {
        requireEnabled(UploadPurpose.AVATAR);
        return finish(userId, uploadId, UploadPurpose.AVATAR, AvatarImage::reencode, "avatars/");
    }

    /**
     * Refuses profile picture uploads while they are switched off: they come back only once each
     * picture is scanned before it shows (docs/PLAN.md section 16).
     */
    private void requireEnabled(UploadPurpose purpose) {
        if (purpose == UploadPurpose.AVATAR && !properties.avatarsEnabled()) {
            throw new ApiException(ErrorCode.FORBIDDEN, "Profile pictures are not available yet.");
        }
    }

    private String finish(UUID userId, UUID uploadId, UploadPurpose purpose, Reencoder reencoder, String keyPrefix) {
        MediaUpload upload = uploads.findById(uploadId)
                .filter(u -> u.canBeFinishedBy(userId, purpose))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Upload not found."));
        Instant now = clock.instant();
        byte[] original;
        try {
            original = storage.read(StorageArea.QUARANTINE, upload.objectKey(), upload.sizeBytes()).orElse(null);
        } catch (ObjectStorage.FileTooLargeException e) {
            original = null;
        }
        if (original == null) {
            if (now.isAfter(upload.expiresAt())) {
                upload.reject(now);
            }
            throw invalid("uploadId", "the file has not been uploaded");
        }
        byte[] safe;
        try {
            safe = reencoder.reencode(original, upload.contentType());
        } catch (InvalidImageException e) {
            log.info("{} upload {} rejected: {}", purpose, uploadId, e.getMessage());
            upload.reject(now);
            deleteAfterCommit(StorageArea.QUARANTINE, upload.objectKey());
            throw invalid("uploadId", e.getMessage());
        }
        String key = keyPrefix + userId + "/" + Ids.newId(clock) + ".jpg";
        storage.write(StorageArea.MEDIA, key, safe, AvatarImage.Format.JPEG.contentType());
        upload.complete(now);
        deleteAfterCommit(StorageArea.QUARANTINE, upload.objectKey());
        return key;
    }

    /**
     * Deletes a file from the media bucket once the current transaction commits, so a rollback
     * never leaves a profile pointing at a deleted file.
     *
     * @param key the media key, or {@code null} to do nothing
     */
    public void deleteMediaAfterCommit(String key) {
        if (key != null) {
            deleteAfterCommit(StorageArea.MEDIA, key);
        }
    }

    private void deleteAfterCommit(StorageArea area, String key) {
        Runnable delete = () -> {
            try {
                storage.delete(area, key);
            } catch (RuntimeException e) {
                // Leftover files are removed by the clean-up job; never fail the request for this.
                log.warn("Could not delete {} object", area, e);
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    delete.run();
                }
            });
        } else {
            delete.run();
        }
    }

    private static ApiException invalid(String field, String message) {
        return new ApiException(ErrorCode.VALIDATION_FAILED, "The upload was not accepted.",
                List.of(new FieldViolation(field, message)), null);
    }

    /** Checks and re-encodes one kind of image. */
    @FunctionalInterface
    private interface Reencoder {
        byte[] reencode(byte[] original, String declaredContentType) throws InvalidImageException;
    }

    /**
     * A created upload.
     *
     * @param uploadId pass this back when the file has been uploaded
     * @param upload how to send the file
     */
    public record UploadTicket(UUID uploadId, PresignedUpload upload) {
    }
}
