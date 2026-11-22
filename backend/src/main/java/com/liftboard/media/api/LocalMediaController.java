package com.liftboard.media.api;

import com.liftboard.common.error.ApiException;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.media.service.LocalObjectStorage;
import com.liftboard.media.service.ObjectStorage;
import com.liftboard.media.service.StorageArea;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Stands in for R2's pre-signed URLs during local development (docs/adr/0007). Exists only when
 * {@code liftboard.media.storage=local}, which production refuses. Each request must carry a valid,
 * unexpired signature made by {@link LocalObjectStorage}; the signature is the credential.
 */
@RestController
@RequestMapping("/api/v1/media/local")
@ConditionalOnProperty(name = "liftboard.media.storage", havingValue = "local", matchIfMissing = true)
@Hidden
public class LocalMediaController {

    private final LocalObjectStorage storage;

    /**
     * Creates the controller.
     *
     * @param storage the local storage; this controller exists only when it is the configured one
     */
    public LocalMediaController(ObjectStorage storage) {
        if (!(storage instanceof LocalObjectStorage local)) {
            throw new IllegalStateException("LocalMediaController needs LocalObjectStorage");
        }
        this.storage = local;
    }

    /**
     * Receives an upload sent to a signed URL.
     *
     * @param area the storage area in the URL
     * @param key the object key in the URL
     * @param expires the expiry in the URL
     * @param type the signed content type
     * @param size the signed size
     * @param sig the signature
     * @param contentType the request's Content-Type, which must equal the signed type
     * @param request the raw request, for its body and length
     * @return 200 when stored
     * @throws IOException if the body cannot be read or stored
     */
    @PutMapping("/{area}/{*key}")
    public ResponseEntity<Void> upload(@PathVariable String area, @PathVariable String key,
            @RequestParam long expires, @RequestParam String type, @RequestParam long size, @RequestParam String sig,
            @RequestHeader(value = "Content-Type", required = false) String contentType,
            HttpServletRequest request) throws IOException {
        StorageArea storageArea = parseArea(area);
        String objectKey = stripSlash(key);
        if (!storage.verifyUpload(storageArea, objectKey, expires, type, size, sig)) {
            throw new ApiException(ErrorCode.FORBIDDEN, "The upload URL is invalid or has expired.");
        }
        if (!type.equals(baseType(contentType)) || request.getContentLengthLong() != size) {
            throw new ApiException(ErrorCode.FORBIDDEN, "The file does not match the upload URL.");
        }
        if (!storage.writeUpload(storageArea, objectKey, request.getInputStream(), size)) {
            throw new ApiException(ErrorCode.FORBIDDEN, "The file does not match the upload URL.");
        }
        return ResponseEntity.ok().build();
    }

    /**
     * Serves a file from a signed URL.
     *
     * @param area the storage area in the URL
     * @param key the object key in the URL
     * @param expires the expiry in the URL
     * @param sig the signature
     * @return the file
     * @throws IOException if the file cannot be read
     */
    @GetMapping("/{area}/{*key}")
    public ResponseEntity<byte[]> download(@PathVariable String area, @PathVariable String key,
            @RequestParam long expires, @RequestParam String sig) throws IOException {
        StorageArea storageArea = parseArea(area);
        String objectKey = stripSlash(key);
        if (storageArea != StorageArea.MEDIA || !storage.verifyDownload(storageArea, objectKey, expires, sig)) {
            throw new ApiException(ErrorCode.FORBIDDEN, "The link is invalid or has expired.");
        }
        Path path = storage.pathFor(storageArea, objectKey);
        try {
            byte[] bytes = Files.readAllBytes(path);
            MediaType type = objectKey.endsWith(".png") ? MediaType.IMAGE_PNG : MediaType.IMAGE_JPEG;
            return ResponseEntity.status(HttpStatus.OK)
                    .contentType(type)
                    .cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePrivate())
                    .body(bytes);
        } catch (NoSuchFileException e) {
            throw new ApiException(ErrorCode.NOT_FOUND);
        }
    }

    private static StorageArea parseArea(String area) {
        return StorageArea.fromSlug(area).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
    }

    private static String stripSlash(String key) {
        return key.startsWith("/") ? key.substring(1) : key;
    }

    private static String baseType(String contentType) {
        if (contentType == null) {
            return "";
        }
        int semicolon = contentType.indexOf(';');
        return (semicolon < 0 ? contentType : contentType.substring(0, semicolon)).strip();
    }
}
