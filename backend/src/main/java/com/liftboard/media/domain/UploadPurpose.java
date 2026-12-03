package com.liftboard.media.domain;

import java.util.Set;

/** What an upload is for. Each purpose has its own size limit and accepted file types. */
public enum UploadPurpose {
    /**
     * A profile picture. Re-encoded to a 512 px square JPEG. Refused while profile pictures are
     * switched off ({@code liftboard.media.avatars-enabled}; docs/PLAN.md section 16).
     */
    AVATAR(5L * 1024 * 1024, Set.of("image/jpeg", "image/png"));

    private final long maxBytes;
    private final Set<String> contentTypes;

    UploadPurpose(long maxBytes, Set<String> contentTypes) {
        this.maxBytes = maxBytes;
        this.contentTypes = contentTypes;
    }

    /**
     * Returns the largest accepted file.
     *
     * @return bytes
     */
    public long maxBytes() {
        return maxBytes;
    }

    /**
     * Returns whether a content type is accepted.
     *
     * @param contentType a MIME type such as {@code image/jpeg}
     * @return {@code true} if accepted
     */
    public boolean accepts(String contentType) {
        return contentType != null && contentTypes.contains(contentType);
    }
}
