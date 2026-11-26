package com.liftboard.gyms.domain;

import java.util.Objects;

/**
 * A gym ready to be saved from an OpenStreetMap element that passed {@link OsmGymRules}.
 *
 * @param type the OSM element type
 * @param osmId the OSM id
 * @param name the name, 1 to {@link Gym#MAX_NAME_LENGTH} characters
 * @param address the address, or {@code null}
 * @param position where it is
 */
public record OsmGym(OsmElementType type, long osmId, String name, String address, GeoPoint position) {

    /** Checks the values. */
    public OsmGym {
        Objects.requireNonNull(type, "type");
        name = Gym.checkName(name);
        address = Gym.checkAddress(address);
        Objects.requireNonNull(position, "position");
    }
}
