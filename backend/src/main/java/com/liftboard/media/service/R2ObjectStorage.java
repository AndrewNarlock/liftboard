package com.liftboard.media.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;

/**
 * Stores files in Cloudflare R2 through its S3-compatible API (docs/adr/0007).
 *
 * <p>Upload URLs sign the key, content type and exact content length, so a client can upload only
 * that one file, of that type and size, within the TTL.
 */
public class R2ObjectStorage implements ObjectStorage {

    private final S3Client client;
    private final S3Presigner presigner;
    private final Map<StorageArea, String> buckets;

    /**
     * Creates the storage.
     *
     * @param client the S3 client pointed at R2
     * @param presigner creates pre-signed URLs with the same credentials
     * @param quarantineBucket the bucket behind {@link StorageArea#QUARANTINE}
     * @param mediaBucket the bucket behind {@link StorageArea#MEDIA}
     */
    public R2ObjectStorage(S3Client client, S3Presigner presigner, String quarantineBucket, String mediaBucket) {
        this.client = client;
        this.presigner = presigner;
        this.buckets = Map.of(StorageArea.QUARANTINE, quarantineBucket, StorageArea.MEDIA, mediaBucket);
    }

    @Override
    public PresignedUpload presignUpload(StorageArea area, String key, String contentType, long sizeBytes, Duration ttl) {
        PresignedPutObjectRequest presigned = presigner.presignPutObject(request -> request
                .signatureDuration(ttl)
                .putObjectRequest(PutObjectRequest.builder()
                        .bucket(buckets.get(area))
                        .key(key)
                        .contentType(contentType)
                        .contentLength(sizeBytes)
                        .build()));
        return new PresignedUpload(presigned.url().toString(), "PUT",
                Map.of("Content-Type", contentType), presigned.expiration());
    }

    @Override
    public String presignDownload(StorageArea area, String key, Duration ttl) {
        PresignedGetObjectRequest presigned = presigner.presignGetObject(request -> request
                .signatureDuration(ttl)
                .getObjectRequest(GetObjectRequest.builder().bucket(buckets.get(area)).key(key).build()));
        return presigned.url().toString();
    }

    @Override
    public Optional<byte[]> read(StorageArea area, String key, long maxBytes) {
        GetObjectRequest request = GetObjectRequest.builder().bucket(buckets.get(area)).key(key).build();
        try (ResponseInputStream<GetObjectResponse> stream = client.getObject(request)) {
            Long length = stream.response().contentLength();
            if (length != null && length > maxBytes) {
                throw new FileTooLargeException();
            }
            byte[] bytes = readAtMost(stream, maxBytes);
            return Optional.of(bytes);
        } catch (NoSuchKeyException e) {
            return Optional.empty();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void write(StorageArea area, String key, byte[] bytes, String contentType) {
        client.putObject(PutObjectRequest.builder()
                        .bucket(buckets.get(area))
                        .key(key)
                        .contentType(contentType)
                        .contentLength((long) bytes.length)
                        .build(),
                RequestBody.fromBytes(bytes));
    }

    @Override
    public void delete(StorageArea area, String key) {
        client.deleteObject(request -> request.bucket(buckets.get(area)).key(key));
    }

    private static byte[] readAtMost(InputStream stream, long maxBytes) throws IOException {
        byte[] bytes = stream.readNBytes((int) Math.min(Integer.MAX_VALUE - 8, maxBytes + 1));
        if (bytes.length > maxBytes) {
            throw new FileTooLargeException();
        }
        return bytes;
    }
}
