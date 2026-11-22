package com.liftboard.media.service;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;

/**
 * Everything the app needs to upload one file straight to storage.
 *
 * @param url where to send the file; absolute for R2, relative to the API for local storage
 * @param method the HTTP method to use (always {@code PUT})
 * @param headers headers the request must carry exactly, because they are part of the signature
 * @param expiresAt when the URL stops working
 */
public record PresignedUpload(String url, String method, Map<String, String> headers, Instant expiresAt) {

    /** Copies the headers so they cannot change later. */
    public PresignedUpload {
        Objects.requireNonNull(url, "url");
        Objects.requireNonNull(method, "method");
        Objects.requireNonNull(expiresAt, "expiresAt");
        headers = Map.copyOf(headers);
    }
}
