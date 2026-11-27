package com.liftboard.gyms.domain;

/**
 * A position in WGS 84 degrees.
 *
 * @param latitude -90 to 90
 * @param longitude -180 to 180
 */
public record GeoPoint(double latitude, double longitude) {

    /** Mean Earth radius in metres (IUGG). */
    private static final double EARTH_RADIUS_M = 6_371_008.8;

    /** Checks the range of both values. */
    public GeoPoint {
        if (!(latitude >= -90 && latitude <= 90)) {
            throw new IllegalArgumentException("latitude must be between -90 and 90");
        }
        if (!(longitude >= -180 && longitude <= 180)) {
            throw new IllegalArgumentException("longitude must be between -180 and 180");
        }
    }

    /**
     * Returns the great-circle distance to another point (haversine on a sphere). Within about
     * 0.5% of the true distance, which is plenty for "is this phone near the gym".
     *
     * @param other the other point
     * @return the distance in metres
     */
    public double distanceMeters(GeoPoint other) {
        double lat1 = Math.toRadians(latitude);
        double lat2 = Math.toRadians(other.latitude);
        double dLat = lat2 - lat1;
        double dLon = Math.toRadians(other.longitude - longitude);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(lat1) * Math.cos(lat2) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * EARTH_RADIUS_M * Math.asin(Math.min(1, Math.sqrt(a)));
    }
}
