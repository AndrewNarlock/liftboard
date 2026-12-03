package com.liftboard.media.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.liftboard.common.crypto.SecretKeys;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.function.Consumer;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.AbortableInputStream;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

/** Both storage implementations and the configuration that chooses between them. */
class StorageTest {

    private static final Instant NOW = Instant.parse("2026-11-22T12:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final byte[] KEY = new byte[32];

    @Nested
    class Local {

        @TempDir
        Path root;

        @Test
        void anUploadUrlVerifiesOnlyForTheSignedKeyTypeSizeAndTime() {
            LocalObjectStorage storage = new LocalObjectStorage(root, KEY, CLOCK);
            PresignedUpload upload = storage.presignUpload(StorageArea.QUARANTINE, "uploads/abc", "image/jpeg", 1234,
                    Duration.ofMinutes(5));
            Params p = Params.of(upload.url());

            assertThat(upload.url()).startsWith("/api/v1/media/local/quarantine/uploads/abc?");
            assertThat(upload.headers()).containsEntry("Content-Type", "image/jpeg");
            assertThat(storage.verifyUpload(StorageArea.QUARANTINE, "uploads/abc", p.expires, "image/jpeg", 1234, p.sig)).isTrue();
            assertThat(storage.verifyUpload(StorageArea.QUARANTINE, "uploads/abd", p.expires, "image/jpeg", 1234, p.sig)).isFalse();
            assertThat(storage.verifyUpload(StorageArea.QUARANTINE, "uploads/abc", p.expires, "image/png", 1234, p.sig)).isFalse();
            assertThat(storage.verifyUpload(StorageArea.QUARANTINE, "uploads/abc", p.expires, "image/jpeg", 9999, p.sig)).isFalse();
            assertThat(storage.verifyUpload(StorageArea.MEDIA, "uploads/abc", p.expires, "image/jpeg", 1234, p.sig)).isFalse();
            assertThat(storage.verifyUpload(StorageArea.QUARANTINE, "uploads/abc", p.expires + 1, "image/jpeg", 1234, p.sig)).isFalse();
            LocalObjectStorage later = new LocalObjectStorage(root, KEY, Clock.fixed(NOW.plusSeconds(301), ZoneOffset.UTC));
            assertThat(later.verifyUpload(StorageArea.QUARANTINE, "uploads/abc", p.expires, "image/jpeg", 1234, p.sig)).isFalse();
        }

        @Test
        void downloadUrlsAreStableForAWhileAndExpire() {
            LocalObjectStorage storage = new LocalObjectStorage(root, KEY, CLOCK);
            String a = storage.presignDownload(StorageArea.MEDIA, "avatars/u/x.jpg", Duration.ofHours(1));
            String b = new LocalObjectStorage(root, KEY, Clock.fixed(NOW.plusSeconds(30), ZoneOffset.UTC))
                    .presignDownload(StorageArea.MEDIA, "avatars/u/x.jpg", Duration.ofHours(1));
            Params p = Params.of(a);

            assertThat(a).isEqualTo(b);
            assertThat(storage.verifyDownload(StorageArea.MEDIA, "avatars/u/x.jpg", p.expires, p.sig)).isTrue();
            assertThat(storage.verifyDownload(StorageArea.MEDIA, "avatars/u/y.jpg", p.expires, p.sig)).isFalse();
            assertThat(new LocalObjectStorage(root, KEY, Clock.fixed(NOW.plus(Duration.ofHours(3)), ZoneOffset.UTC))
                    .verifyDownload(StorageArea.MEDIA, "avatars/u/x.jpg", p.expires, p.sig)).isFalse();
        }

        @Test
        void refusesKeysThatCouldEscapeTheFolder() {
            LocalObjectStorage storage = new LocalObjectStorage(root, KEY, CLOCK);
            for (String key : new String[] {"../etc/passwd", "a/../../b", "/abs", "a//b", "a\\b", "ok/..", ""}) {
                assertThatThrownBy(() -> storage.pathFor(StorageArea.MEDIA, key)).isInstanceOf(IllegalArgumentException.class);
                assertThat(storage.verifyDownload(StorageArea.MEDIA, key, Long.MAX_VALUE, "x")).isFalse();
            }
        }

        @Test
        void writesReadsAndDeletes() throws Exception {
            LocalObjectStorage storage = new LocalObjectStorage(root, KEY, CLOCK);
            storage.write(StorageArea.MEDIA, "a/b.jpg", new byte[] {1, 2, 3}, "image/jpeg");

            assertThat(storage.read(StorageArea.MEDIA, "a/b.jpg", 10)).hasValueSatisfying(b -> assertThat(b).hasSize(3));
            assertThatThrownBy(() -> storage.read(StorageArea.MEDIA, "a/b.jpg", 2))
                    .isInstanceOf(ObjectStorage.FileTooLargeException.class);
            storage.delete(StorageArea.MEDIA, "a/b.jpg");
            storage.delete(StorageArea.MEDIA, "a/b.jpg");
            assertThat(storage.read(StorageArea.MEDIA, "a/b.jpg", 10)).isEmpty();
        }

        @Test
        void anUploadMustBeExactlyTheSignedSize() throws Exception {
            LocalObjectStorage storage = new LocalObjectStorage(root, KEY, CLOCK);

            assertThat(storage.writeUpload(StorageArea.QUARANTINE, "u/1", new ByteArrayInputStream(new byte[5]), 4)).isFalse();
            assertThat(storage.writeUpload(StorageArea.QUARANTINE, "u/2", new ByteArrayInputStream(new byte[3]), 4)).isFalse();
            assertThat(storage.writeUpload(StorageArea.QUARANTINE, "u/3", new ByteArrayInputStream(new byte[4]), 4)).isTrue();
            assertThat(Files.exists(storage.pathFor(StorageArea.QUARANTINE, "u/1"))).isFalse();
            assertThat(Files.size(storage.pathFor(StorageArea.QUARANTINE, "u/3"))).isEqualTo(4);
        }
    }

    @Nested
    class R2 {

        private final S3Presigner presigner = S3Presigner.builder()
                .endpointOverride(URI.create("https://account.r2.cloudflarestorage.com"))
                .region(Region.of("auto"))
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("id", "secret")))
                .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
                .build();
        private final S3Client client = mock(S3Client.class);
        private final R2ObjectStorage storage = new R2ObjectStorage(client, presigner, "q-bucket", "m-bucket");

        @Test
        void uploadUrlsSignTheTypeAndExactLength() {
            PresignedUpload upload = storage.presignUpload(StorageArea.QUARANTINE, "uploads/abc", "image/png", 4321,
                    Duration.ofMinutes(5));

            assertThat(upload.url()).startsWith("https://account.r2.cloudflarestorage.com/q-bucket/uploads/abc?")
                    .contains("X-Amz-Expires=300")
                    .contains("X-Amz-SignedHeaders=content-length%3Bcontent-type%3Bhost");
            assertThat(upload.method()).isEqualTo("PUT");
            assertThat(upload.headers()).containsEntry("Content-Type", "image/png");
        }

        @Test
        void downloadUrlsPointAtTheMediaBucket() {
            assertThat(storage.presignDownload(StorageArea.MEDIA, "avatars/x.jpg", Duration.ofHours(1)))
                    .startsWith("https://account.r2.cloudflarestorage.com/m-bucket/avatars/x.jpg?")
                    .contains("X-Amz-Expires=3600");
        }

        @Test
        void readsWritesAndDeletesThroughTheClient() {
            when(client.getObject(any(GetObjectRequest.class))).thenReturn(stream(new byte[] {1, 2, 3}));
            assertThat(storage.read(StorageArea.QUARANTINE, "k", 10)).hasValueSatisfying(b -> assertThat(b).hasSize(3));

            storage.write(StorageArea.MEDIA, "k", new byte[] {9}, "image/jpeg");
            verify(client).putObject(any(PutObjectRequest.class), any(RequestBody.class));
            storage.delete(StorageArea.MEDIA, "k");
            verify(client).deleteObject(org.mockito.ArgumentMatchers.<Consumer<DeleteObjectRequest.Builder>>any());
        }

        @Test
        void aMissingObjectIsEmptyAndAnOversizedOneIsRefused() {
            when(client.getObject(any(GetObjectRequest.class))).thenThrow(NoSuchKeyException.builder().build());
            assertThat(storage.read(StorageArea.QUARANTINE, "missing", 10)).isEmpty();

            S3Client big = mock(S3Client.class);
            when(big.getObject(any(GetObjectRequest.class))).thenReturn(stream(new byte[20]));
            assertThatThrownBy(() -> new R2ObjectStorage(big, presigner, "q", "m").read(StorageArea.QUARANTINE, "k", 10))
                    .isInstanceOf(ObjectStorage.FileTooLargeException.class);
        }

        private static ResponseInputStream<GetObjectResponse> stream(byte[] bytes) {
            return new ResponseInputStream<>(GetObjectResponse.builder().contentLength((long) bytes.length).build(),
                    AbortableInputStream.create(new ByteArrayInputStream(bytes)));
        }
    }

    @Nested
    class Configuration {

        @TempDir
        Path root;

        private final SecretKeys keys = new SecretKeys("k1", KEY, KEY);

        @Test
        void localByDefaultAndRefusedInProduction() {
            MediaProperties local = props(MediaProperties.Storage.LOCAL, new MediaProperties.R2(null, null, null, "q", "m"));

            assertThat(new StorageConfig().objectStorage(local, keys, CLOCK, false)).isInstanceOf(LocalObjectStorage.class);
            assertThatThrownBy(() -> new StorageConfig().objectStorage(local, keys, CLOCK, true))
                    .hasMessageContaining("development only");
        }

        @Test
        void r2NeedsItsSettings() {
            MediaProperties missing = props(MediaProperties.Storage.R2, new MediaProperties.R2("", "id", "secret", "q", "m"));
            MediaProperties complete = props(MediaProperties.Storage.R2,
                    new MediaProperties.R2("https://account.r2.cloudflarestorage.com", "id", "secret", "q", "m"));

            assertThatThrownBy(() -> new StorageConfig().objectStorage(missing, keys, CLOCK, true))
                    .hasMessageContaining("liftboard.media.r2.endpoint");
            assertThat(new StorageConfig().objectStorage(complete, keys, CLOCK, true)).isInstanceOf(R2ObjectStorage.class);
            assertThat(complete.r2().toString()).doesNotContain("secret");
        }

        private MediaProperties props(MediaProperties.Storage storage, MediaProperties.R2 r2) {
            return new MediaProperties(storage, Duration.ofMinutes(5), Duration.ofHours(1),
                    new MediaProperties.Local(root), r2, false);
        }
    }

    /** Pulls the expiry and signature out of a local storage URL. */
    private record Params(long expires, String sig) {
        static Params of(String url) {
            long expires = 0;
            String sig = null;
            for (String pair : url.substring(url.indexOf('?') + 1).split("&")) {
                String[] kv = pair.split("=", 2);
                String value = URLDecoder.decode(kv[1], StandardCharsets.UTF_8);
                if (kv[0].equals("expires")) {
                    expires = Long.parseLong(value);
                } else if (kv[0].equals("sig")) {
                    sig = value;
                }
            }
            return new Params(expires, sig);
        }
    }
}
