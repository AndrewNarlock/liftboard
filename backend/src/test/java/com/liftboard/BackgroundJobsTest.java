package com.liftboard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.liftboard.auth.repository.OneTimeCodeRepository;
import com.liftboard.auth.repository.PendingSignupRepository;
import com.liftboard.auth.repository.RefreshTokenRepository;
import com.liftboard.auth.service.AuthCleanupJob;
import com.liftboard.common.email.EmailMessage;
import com.liftboard.common.email.EmailSender;
import com.liftboard.common.email.Mailer;
import com.liftboard.common.id.Ids;
import com.liftboard.media.domain.MediaUpload;
import com.liftboard.media.domain.UploadPurpose;
import com.liftboard.media.domain.UploadStatus;
import com.liftboard.media.repository.MediaDeletionQueue;
import com.liftboard.media.repository.MediaDeletionQueue.QueuedFile;
import com.liftboard.media.repository.MediaUploadRepository;
import com.liftboard.media.service.MediaCleanupJob;
import com.liftboard.media.service.MediaProperties;
import com.liftboard.media.service.MediaUrls;
import com.liftboard.media.service.ObjectStorage;
import com.liftboard.media.service.StorageArea;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Worker jobs and the background mailer, which the API-mode integration tests do not run. */
class BackgroundJobsTest {

    private static final Instant NOW = Instant.parse("2026-11-22T12:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @Test
    void authCleanupDeletesRowsThatExpiredMoreThanADayAgo() {
        RefreshTokenRepository tokens = mock(RefreshTokenRepository.class);
        PendingSignupRepository pending = mock(PendingSignupRepository.class);
        OneTimeCodeRepository codes = mock(OneTimeCodeRepository.class);
        Instant cutoff = NOW.minus(Duration.ofDays(1));
        when(tokens.deleteExpiredBefore(cutoff)).thenReturn(3);
        when(pending.deleteExpiredBefore(cutoff)).thenReturn(2);
        when(codes.deleteExpiredBefore(cutoff)).thenReturn(1);

        assertThat(new AuthCleanupJob(tokens, pending, codes, CLOCK).deleteExpired()).isEqualTo(6);
    }

    @Test
    void mediaCleanupDeletesAbandonedUploadsAndRetriesFailures() {
        MediaUploadRepository uploads = mock(MediaUploadRepository.class);
        ObjectStorage storage = mock(ObjectStorage.class);
        MediaUpload ok = upload("uploads/ok");
        MediaUpload failing = upload("uploads/failing");
        when(uploads.findStale(eq(UploadStatus.PENDING), eq(NOW.minus(Duration.ofHours(1))), any(Pageable.class)))
                .thenReturn(List.of(ok, failing));
        doThrow(new RuntimeException("storage down")).when(storage).delete(StorageArea.QUARANTINE, "uploads/failing");

        int cleaned = new MediaCleanupJob(uploads, mock(MediaDeletionQueue.class), storage, CLOCK)
                .removeAbandonedUploads();

        assertThat(cleaned).isEqualTo(2);
        assertThat(ok.status()).isEqualTo(UploadStatus.REJECTED);
        assertThat(failing.status()).as("kept for the next run").isEqualTo(UploadStatus.PENDING);
    }

    @Test
    void queuedFilesAreDeletedFromStorageAndFailuresStayQueued() {
        MediaDeletionQueue queue = mock(MediaDeletionQueue.class);
        ObjectStorage storage = mock(ObjectStorage.class);
        QueuedFile photo = new QueuedFile("MEDIA", "posts/u/1.jpg");
        QueuedFile upload = new QueuedFile("QUARANTINE", "uploads/2");
        QueuedFile failing = new QueuedFile("MEDIA", "avatars/u/3.jpg");
        when(queue.oldest(200)).thenReturn(List.of(photo, upload, failing));
        doThrow(new RuntimeException("storage down")).when(storage).delete(StorageArea.MEDIA, "avatars/u/3.jpg");

        int deleted = new MediaCleanupJob(mock(MediaUploadRepository.class), queue, storage, CLOCK)
                .deleteQueuedFiles();

        assertThat(deleted).isEqualTo(2);
        verify(storage).delete(StorageArea.MEDIA, "posts/u/1.jpg");
        verify(storage).delete(StorageArea.QUARANTINE, "uploads/2");
        verify(queue).remove(photo);
        verify(queue).remove(upload);
        verify(queue, never()).remove(failing);
    }

    @Test
    void mediaUrlsAreNullWithoutAKeyAndNeverBreakAResponse() {
        ObjectStorage storage = mock(ObjectStorage.class);
        MediaProperties properties = new MediaProperties(MediaProperties.Storage.LOCAL, Duration.ofMinutes(5),
                Duration.ofHours(1), new MediaProperties.Local(java.nio.file.Path.of(".")),
                new MediaProperties.R2(null, null, null, "q", "m"), false);
        when(storage.presignDownload(StorageArea.MEDIA, "ok", Duration.ofHours(1))).thenReturn("/url");
        when(storage.presignDownload(StorageArea.MEDIA, "bad", Duration.ofHours(1))).thenThrow(new RuntimeException());
        MediaUrls urls = new MediaUrls(storage, properties);

        assertThat(urls.signedUrl(null)).isNull();
        assertThat(urls.signedUrl("ok")).isEqualTo("/url");
        assertThat(urls.signedUrl("bad")).isNull();
    }

    @Test
    void theMailerSendsOnlyAfterCommitAndDropsOnRollback() {
        List<EmailMessage> sent = new ArrayList<>();
        Mailer mailer = new Mailer(sent::add, Runnable::run);
        EmailMessage message = new EmailMessage("a@example.com", "Subject", "Body 123456");

        TransactionSynchronizationManager.initSynchronization();
        try {
            mailer.send(message);
            assertThat(sent).as("nothing before commit").isEmpty();
            TransactionSynchronizationManager.getSynchronizations().forEach(s -> s.afterCommit());
            assertThat(sent).containsExactly(message);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }

        mailer.send(message);
        assertThat(sent).as("outside a transaction it sends straight away").hasSize(2);
        assertThat(message.toString()).doesNotContain("a@example.com", "123456");
    }

    @Test
    void aFailingMailServerNeverBreaksTheCaller() {
        EmailSender broken = m -> {
            throw new IllegalStateException("smtp down");
        };
        assertThatCode(() -> new Mailer(broken, Runnable::run).send(new EmailMessage("a@example.com", "s", "b")))
                .doesNotThrowAnyException();
    }

    private static MediaUpload upload(String key) {
        return new MediaUpload(Ids.newId(), Ids.newId(), UploadPurpose.AVATAR, key, "image/jpeg", 100,
                NOW.minus(Duration.ofHours(2)), NOW.minus(Duration.ofHours(2)).plusSeconds(300));
    }
}
