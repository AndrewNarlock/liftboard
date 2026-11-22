package com.liftboard.media.service;

import java.util.Locale;
import java.util.Optional;

/** The two storage areas from docs/PLAN.md section 12. Both are private. */
public enum StorageArea {
    /** Where uploads land, unchecked. Nothing here is ever shown to anyone. */
    QUARANTINE,
    /** Checked, re-encoded files that the app may display through signed URLs. */
    MEDIA;

    /**
     * Returns the name used in local storage URLs and folders.
     *
     * @return for example {@code media}
     */
    public String slug() {
        return name().toLowerCase(Locale.ROOT);
    }

    /**
     * Parses a slug.
     *
     * @param slug for example {@code media}
     * @return the area, or empty if unknown
     */
    public static Optional<StorageArea> fromSlug(String slug) {
        for (StorageArea area : values()) {
            if (area.slug().equals(slug)) {
                return Optional.of(area);
            }
        }
        return Optional.empty();
    }
}
