package com.liftboard.gyms.domain;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * One element from an OpenStreetMap download, reduced to what the gym import reads.
 *
 * @param type node, way or relation
 * @param id the OSM id, unique within its type
 * @param position the point, or for a way or relation its centre; {@code null} if the download had none
 * @param tags the element's tags, such as {@code name} and {@code addr:street}
 */
public record OsmElement(OsmElementType type, long id, GeoPoint position, Map<String, String> tags) {

    /** Copies the tags. */
    public OsmElement {
        Objects.requireNonNull(type, "type");
        tags = tags == null ? Map.of() : Map.copyOf(tags);
    }

    /**
     * Returns a tag's value, trimmed.
     *
     * @param key the tag
     * @return the value, or empty if the tag is missing or blank
     */
    public Optional<String> tag(String key) {
        String value = tags.get(key);
        return value == null || value.isBlank() ? Optional.empty() : Optional.of(value.strip());
    }
}
