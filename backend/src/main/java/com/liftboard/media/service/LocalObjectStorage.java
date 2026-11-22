package com.liftboard.media.service;

import com.liftboard.common.crypto.Hashing;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Stores files on this machine's disk, for development without an R2 account (docs/adr/0007).
 *
 * <p>Upload and download URLs point at {@code LocalMediaController} and carry an HMAC signature
 * over the method, area, key, expiry and (for uploads) the exact type and size, so they behave
 * like R2's pre-signed URLs: one file, one key, a few minutes. Production refuses this storage.
 */
public class LocalObjectStorage implements ObjectStorage {

    /** Where the controller listens. URLs are relative, and the app resolves them against the API. */
    public static final String URL_PREFIX = "/api/v1/media/local/";

    /** Keys are made by the server; this pattern also rules out path traversal such as {@code ..}. */
    private static final Pattern SAFE_KEY = Pattern.compile("^[A-Za-z0-9_-]+(/[A-Za-z0-9_-]+)*(\\.[a-z0-9]{1,5})?$");

    private final Path root;
    private final byte[] hmacKey;
    private final Clock clock;

    /**
     * Creates the storage.
     *
     * @param root the folder holding one sub-folder per area
     * @param hmacKey signs the URLs
     * @param clock the application clock
     */
    public LocalObjectStorage(Path root, byte[] hmacKey, Clock clock) {
        this.root = root.toAbsolutePath().normalize();
        this.hmacKey = hmacKey.clone();
        this.clock = clock;
        try {
            for (StorageArea area : StorageArea.values()) {
                Files.createDirectories(this.root.resolve(area.slug()));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot create local media folder " + this.root, e);
        }
    }

    @Override
    public PresignedUpload presignUpload(StorageArea area, String key, String contentType, long sizeBytes, Duration ttl) {
        requireSafeKey(key);
        Instant expires = clock.instant().plus(ttl);
        long expiresEpoch = expires.getEpochSecond();
        String signature = sign("PUT", area, key, expiresEpoch, contentType, sizeBytes);
        String url = URL_PREFIX + area.slug() + "/" + key
                + "?expires=" + expiresEpoch
                + "&type=" + URLEncoder.encode(contentType, StandardCharsets.UTF_8)
                + "&size=" + sizeBytes
                + "&sig=" + signature;
        return new PresignedUpload(url, "PUT", Map.of("Content-Type", contentType), expires);
    }

    @Override
    public String presignDownload(StorageArea area, String key, Duration ttl) {
        requireSafeKey(key);
        // Rounded up to the next whole TTL window, so the same file has the same URL for a while
        // and the app's image cache keeps working.
        long window = Math.max(60, ttl.toSeconds());
        long expiresEpoch = ((clock.instant().getEpochSecond() / window) + 2) * window;
        return URL_PREFIX + area.slug() + "/" + key + "?expires=" + expiresEpoch
                + "&sig=" + sign("GET", area, key, expiresEpoch, "", 0);
    }

    /**
     * Checks an upload URL's signature and expiry. Used by the controller.
     *
     * @param area the area in the URL
     * @param key the key in the URL
     * @param expiresEpoch the expiry in the URL
     * @param contentType the type in the URL
     * @param sizeBytes the size in the URL
     * @param signature the signature in the URL
     * @return {@code true} if the URL was issued by this server and has not expired
     */
    public boolean verifyUpload(StorageArea area, String key, long expiresEpoch, String contentType, long sizeBytes,
            String signature) {
        return isSafeKey(key) && notExpired(expiresEpoch)
                && constantTimeEquals(signature, sign("PUT", area, key, expiresEpoch, contentType, sizeBytes));
    }

    /**
     * Checks a download URL's signature and expiry. Used by the controller.
     *
     * @param area the area in the URL
     * @param key the key in the URL
     * @param expiresEpoch the expiry in the URL
     * @param signature the signature in the URL
     * @return {@code true} if the URL was issued by this server and has not expired
     */
    public boolean verifyDownload(StorageArea area, String key, long expiresEpoch, String signature) {
        return isSafeKey(key) && notExpired(expiresEpoch)
                && constantTimeEquals(signature, sign("GET", area, key, expiresEpoch, "", 0));
    }

    /**
     * Writes an uploaded stream, refusing to store more than the signed size.
     *
     * @param area where to write
     * @param key the object key
     * @param body the request body
     * @param sizeBytes the exact size that was signed
     * @return {@code true} if exactly {@code sizeBytes} bytes arrived and were stored
     * @throws IOException if reading or writing fails
     */
    public boolean writeUpload(StorageArea area, String key, InputStream body, long sizeBytes) throws IOException {
        Path target = pathFor(area, key);
        Files.createDirectories(target.getParent());
        Path temp = Files.createTempFile(target.getParent(), ".upload-", ".tmp");
        try {
            long written;
            try (InputStream limited = body) {
                byte[] bytes = limited.readNBytes((int) Math.min(Integer.MAX_VALUE, sizeBytes + 1));
                written = bytes.length;
                if (written != sizeBytes) {
                    return false;
                }
                Files.write(temp, bytes);
            }
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            return true;
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    @Override
    public Optional<byte[]> read(StorageArea area, String key, long maxBytes) {
        Path path = pathFor(area, key);
        try {
            if (Files.size(path) > maxBytes) {
                throw new FileTooLargeException();
            }
            return Optional.of(Files.readAllBytes(path));
        } catch (NoSuchFileException e) {
            return Optional.empty();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void write(StorageArea area, String key, byte[] bytes, String contentType) {
        Path path = pathFor(area, key);
        try {
            Files.createDirectories(path.getParent());
            Files.write(path, bytes);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void delete(StorageArea area, String key) {
        try {
            Files.deleteIfExists(pathFor(area, key));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Resolves a key to a file inside the area's folder.
     *
     * @param area the area
     * @param key a server-made key
     * @return the file path, guaranteed to be inside the area's folder
     * @throws IllegalArgumentException if the key is not a safe key
     */
    public Path pathFor(StorageArea area, String key) {
        requireSafeKey(key);
        Path base = root.resolve(area.slug());
        Path path = base.resolve(key).normalize();
        if (!path.startsWith(base)) {
            throw new IllegalArgumentException("key escapes the storage folder");
        }
        return path;
    }

    private boolean notExpired(long expiresEpoch) {
        return clock.instant().getEpochSecond() <= expiresEpoch;
    }

    private String sign(String method, StorageArea area, String key, long expiresEpoch, String contentType, long size) {
        return Hashing.hmacSha256Hex(hmacKey,
                "local-media\n" + method + "\n" + area.slug() + "\n" + key + "\n" + expiresEpoch + "\n" + contentType + "\n" + size);
    }

    private static boolean constantTimeEquals(String a, String b) {
        return a != null && Hashing.constantTimeEquals(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    private static boolean isSafeKey(String key) {
        return key != null && key.length() <= 300 && SAFE_KEY.matcher(key).matches();
    }

    private static void requireSafeKey(String key) {
        if (!isSafeKey(key)) {
            throw new IllegalArgumentException("unsafe object key");
        }
    }
}
