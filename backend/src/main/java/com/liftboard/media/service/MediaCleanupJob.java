package com.liftboard.media.service;

import com.liftboard.media.domain.MediaUpload;
import com.liftboard.media.domain.UploadStatus;
import com.liftboard.media.repository.MediaDeletionQueue;
import com.liftboard.media.repository.MediaDeletionQueue.QueuedFile;
import com.liftboard.media.repository.MediaUploadRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Removes uploads that were never finished (deletes the quarantined file and marks the record
 * rejected), and deletes the files queued in {@code media_deletions}. Runs in the worker only.
 */
@Component
@ConditionalOnProperty(name = "liftboard.worker.enabled", havingValue = "true")
public class MediaCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(MediaCleanupJob.class);
    /** Grace period after a URL expires, so an upload that is still arriving can finish. */
    static final Duration GRACE = Duration.ofHours(1);
    private static final int BATCH = 200;

    private final MediaUploadRepository uploads;
    private final MediaDeletionQueue deletions;
    private final ObjectStorage storage;
    private final Clock clock;

    /**
     * Creates the job.
     *
     * @param uploads upload records
     * @param deletions files queued for deletion
     * @param storage where files live
     * @param clock the application clock
     */
    public MediaCleanupJob(MediaUploadRepository uploads, MediaDeletionQueue deletions, ObjectStorage storage,
            Clock clock) {
        this.uploads = uploads;
        this.deletions = deletions;
        this.storage = storage;
        this.clock = clock;
    }

    /**
     * Cleans up one batch of abandoned uploads. Runs every 15 minutes.
     *
     * @return how many uploads were cleaned up
     */
    @Scheduled(fixedDelayString = "PT15M", initialDelayString = "PT1M")
    @Transactional
    public int removeAbandonedUploads() {
        Instant now = clock.instant();
        List<MediaUpload> stale = uploads.findStale(UploadStatus.PENDING, now.minus(GRACE), PageRequest.of(0, BATCH));
        for (MediaUpload upload : stale) {
            try {
                storage.delete(StorageArea.QUARANTINE, upload.objectKey());
            } catch (RuntimeException e) {
                log.warn("Could not delete an abandoned upload; will retry next run", e);
                continue;
            }
            upload.reject(now);
        }
        if (!stale.isEmpty()) {
            log.info("Removed {} abandoned uploads", stale.size());
        }
        return stale.size();
    }

    /**
     * Deletes one batch of queued files from storage, then their rows. A file that cannot be
     * deleted stays queued for the next run. Runs every 15 minutes.
     *
     * @return how many files were deleted
     */
    @Scheduled(fixedDelayString = "PT15M", initialDelayString = "PT2M")
    @Transactional
    public int deleteQueuedFiles() {
        int deleted = 0;
        for (QueuedFile file : deletions.oldest(BATCH)) {
            try {
                storage.delete(StorageArea.valueOf(file.area()), file.objectKey());
            } catch (RuntimeException e) {
                log.warn("Could not delete a queued {} file; will retry next run", file.area(), e);
                continue;
            }
            deletions.remove(file);
            deleted++;
        }
        if (deleted > 0) {
            log.info("Deleted {} queued files", deleted);
        }
        return deleted;
    }
}
