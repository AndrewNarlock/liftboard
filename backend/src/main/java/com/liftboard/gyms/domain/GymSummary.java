package com.liftboard.gyms.domain;

import java.util.Objects;
import java.util.UUID;

/**
 * The few fields the map, search and gym lists need, read straight from a query.
 *
 * @param id the gym
 * @param name its name
 * @param address its address, or {@code null}
 * @param position where it is
 * @param distanceMeters how far it is from the point the caller searched around, or {@code null}
 *     when the query had no point
 */
public record GymSummary(UUID id, String name, String address, GeoPoint position, Double distanceMeters) {

    /** Checks the required values. */
    public GymSummary {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(position, "position");
    }
}
