package com.liftboard.media.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Turns stored media keys into short-lived signed URLs for the app. */
@Service
public class MediaUrls {

    private static final Logger log = LoggerFactory.getLogger(MediaUrls.class);

    private final ObjectStorage storage;
    private final MediaProperties properties;

    /**
     * Creates the service.
     *
     * @param storage signs the URLs
     * @param properties how long URLs last
     */
    public MediaUrls(ObjectStorage storage, MediaProperties properties) {
        this.storage = storage;
        this.properties = properties;
    }

    /**
     * Returns a signed URL for a file in the media bucket.
     *
     * @param key the media key, may be {@code null}
     * @return the URL, or {@code null} if there is no key or the URL cannot be made; a missing
     *     picture must never break a profile response
     */
    public String signedUrl(String key) {
        if (key == null) {
            return null;
        }
        try {
            return storage.presignDownload(StorageArea.MEDIA, key, properties.downloadUrlTtl());
        } catch (RuntimeException e) {
            log.warn("Could not sign a media URL", e);
            return null;
        }
    }
}
