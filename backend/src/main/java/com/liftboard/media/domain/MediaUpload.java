package com.liftboard.media.domain;

import com.liftboard.common.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * A pre-signed upload handed to a user. Ties the storage key to its owner, so only that user can
 * finish the upload, and records the type and size the URL was signed for.
 */
@Entity
@Table(name = "media_uploads")
public class MediaUpload extends BaseEntity {

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "purpose", nullable = false, updatable = false)
    private UploadPurpose purpose;

    @Column(name = "object_key", nullable = false, updatable = false)
    private String objectKey;

    @Column(name = "content_type", nullable = false, updatable = false)
    private String contentType;

    @Column(name = "size_bytes", nullable = false, updatable = false)
    private int sizeBytes;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private UploadStatus status = UploadStatus.PENDING;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    /** For JPA only. */
    protected MediaUpload() {
    }

    /**
     * Records a new pending upload.
     *
     * @param id the upload id, also used in the storage key
     * @param userId who may finish it
     * @param purpose what it is for
     * @param objectKey where the file goes in the quarantine bucket
     * @param contentType the type the URL is signed for; must be accepted by the purpose
     * @param sizeBytes the exact size the URL is signed for; must be within the purpose's limit
     * @param now the current time
     * @param expiresAt when the upload URL stops working
     */
    public MediaUpload(UUID id, UUID userId, UploadPurpose purpose, String objectKey, String contentType,
            int sizeBytes, Instant now, Instant expiresAt) {
        super(id);
        this.userId = Objects.requireNonNull(userId, "userId");
        this.purpose = Objects.requireNonNull(purpose, "purpose");
        if (!purpose.accepts(contentType)) {
            throw new IllegalArgumentException("content type not accepted for " + purpose);
        }
        if (sizeBytes <= 0 || sizeBytes > purpose.maxBytes()) {
            throw new IllegalArgumentException("size out of range for " + purpose);
        }
        this.objectKey = Objects.requireNonNull(objectKey, "objectKey");
        this.contentType = contentType;
        this.sizeBytes = sizeBytes;
        this.createdAt = Objects.requireNonNull(now, "now");
        this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
    }

    /**
     * Returns whether the given user may finish this upload now.
     *
     * @param caller the user trying to finish it
     * @param purposeWanted what the caller wants to use it for
     * @return {@code true} if it belongs to the caller, is for that purpose, and is still pending
     */
    public boolean canBeFinishedBy(UUID caller, UploadPurpose purposeWanted) {
        return userId.equals(caller) && purpose == purposeWanted && status == UploadStatus.PENDING;
    }

    /**
     * Marks the upload as checked and moved.
     *
     * @param now the current time
     */
    public void complete(Instant now) {
        requirePending();
        this.status = UploadStatus.COMPLETED;
        this.completedAt = now;
    }

    /**
     * Marks the upload as rejected (failed a check, or never arrived).
     *
     * @param now the current time
     */
    public void reject(Instant now) {
        requirePending();
        this.status = UploadStatus.REJECTED;
        this.completedAt = now;
    }

    private void requirePending() {
        if (status != UploadStatus.PENDING) {
            throw new IllegalStateException("upload is already " + status);
        }
    }

    /** @return who may finish it */
    public UUID userId() {
        return userId;
    }

    /** @return what it is for */
    public UploadPurpose purpose() {
        return purpose;
    }

    /** @return the key in the quarantine bucket */
    public String objectKey() {
        return objectKey;
    }

    /** @return the signed content type */
    public String contentType() {
        return contentType;
    }

    /** @return the signed size in bytes */
    public int sizeBytes() {
        return sizeBytes;
    }

    /** @return the current status */
    public UploadStatus status() {
        return status;
    }

    /** @return when the URL stops working */
    public Instant expiresAt() {
        return expiresAt;
    }
}
