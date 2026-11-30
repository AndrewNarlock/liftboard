package com.liftboard.media.domain;

import java.util.Set;

/** What an upload is for. Each purpose has its own size limit and accepted file types. */
public enum UploadPurpose {
    /** A profile photo. Re-encoded to a 512 px square JPEG. */
    AVATAR(5L * 1024 * 1024, Set.of("image/jpeg", "image/png")),
    /** A photo in a post. Re-encoded to a JPEG at most 1600 px on its long side. */
    POST_PHOTO(10L * 1024 * 1024, Set.of("image/jpeg", "image/png"));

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
