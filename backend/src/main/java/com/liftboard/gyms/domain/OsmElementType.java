package com.liftboard.gyms.domain;

import java.util.Locale;
import java.util.Optional;

/** The kind of OpenStreetMap element a gym was imported from. OSM ids are unique only per kind. */
public enum OsmElementType {
    /** A single point. */
    NODE,
    /** An outline, such as a building; its centre is used. */
    WAY,
    /** A group of elements; its centre is used. */
    RELATION;

    /**
     * Reads the lowercase name used by the Overpass API.
     *
     * @param value {@code node}, {@code way} or {@code relation}
     * @return the type, or empty for anything else
     */
    public static Optional<OsmElementType> fromOverpass(String value) {
        if (value == null) {
            return Optional.empty();
        }
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "node" -> Optional.of(NODE);
            case "way" -> Optional.of(WAY);
            case "relation" -> Optional.of(RELATION);
            default -> Optional.empty();
        };
    }
}
