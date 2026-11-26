package com.liftboard.gyms.domain;

import java.util.List;
import java.util.Locale;

/**
 * A rectangle on the map in WGS 84 degrees, as the map screen sends it.
 *
 * <p>{@code west} may be greater than {@code east}: the box then crosses the antimeridian
 * (longitude 180), and {@link #parts()} splits it into two boxes that do not.
 *
 * @param west the western edge, -180 to 180
 * @param south the southern edge, -90 to 90, below {@code north}
 * @param east the eastern edge, -180 to 180, different from {@code west}
 * @param north the northern edge, -90 to 90
 */
public record BoundingBox(double west, double south, double east, double north) {

    /** Checks the edges. */
    public BoundingBox {
        checkLongitude(west, "west");
        checkLongitude(east, "east");
        checkLatitude(south, "south");
        checkLatitude(north, "north");
        if (south >= north) {
            throw new IllegalArgumentException("south must be less than north");
        }
        if (west == east) {
            throw new IllegalArgumentException("west and east must differ");
        }
    }

    /**
     * Reads the {@code west,south,east,north} form used in query strings.
     *
     * @param text for example {@code -122.6,47.2,-122.5,47.3}
     * @return the box
     * @throws IllegalArgumentException if it is not four numbers forming a valid box
     */
    public static BoundingBox parse(String text) {
        if (text == null || text.length() > 100) {
            throw new IllegalArgumentException("must be west,south,east,north");
        }
        String[] parts = text.split(",", -1);
        if (parts.length != 4) {
            throw new IllegalArgumentException("must be west,south,east,north");
        }
        double[] values = new double[4];
        for (int i = 0; i < 4; i++) {
            try {
                values[i] = Double.parseDouble(parts[i].trim());
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("must be west,south,east,north", e);
            }
        }
        return new BoundingBox(values[0], values[1], values[2], values[3]);
    }

    /** @return {@code true} if the box crosses longitude 180 */
    public boolean crossesAntimeridian() {
        return west > east;
    }

    /**
     * Returns the box as one or two boxes that do not cross the antimeridian, ready for a
     * planar bounding-box query.
     *
     * @return one box, or two when this one crosses longitude 180
     */
    public List<BoundingBox> parts() {
        if (!crossesAntimeridian()) {
            return List.of(this);
        }
        return List.of(new BoundingBox(west, south, 180, north), new BoundingBox(-180, south, east, north));
    }

    /** @return the larger of the box's width and height, in degrees */
    public double span() {
        double width = crossesAntimeridian() ? 360 - west + east : east - west;
        return Math.max(width, north - south);
    }

    /**
     * Grows the box outward to a grid whose cell size depends on the box's own size (a quarter of
     * its span, rounded down to a power of two). Neighbouring requests at the same zoom then round
     * to the same box, so they can share one cached answer; the map is still covered completely.
     *
     * @return a box that contains this one, with edges on the grid
     */
    public BoundingBox snappedToGrid() {
        double step = Math.pow(2, Math.floor(Math.log(span() / 4) / Math.log(2)));
        double snappedWest = Math.max(-180, Math.floor(west / step) * step);
        double snappedEast = Math.min(180, Math.ceil(east / step) * step);
        double snappedSouth = Math.max(-90, Math.floor(south / step) * step);
        double snappedNorth = Math.min(90, Math.ceil(north / step) * step);
        if (!crossesAntimeridian() && snappedEast - snappedWest >= 360) {
            return new BoundingBox(-180, snappedSouth, 180, snappedNorth);
        }
        if (crossesAntimeridian() && snappedWest <= snappedEast) {
            // A box crossing the antimeridian whose rounded edges meet or overlap: the whole world.
            return new BoundingBox(-180, snappedSouth, 180, snappedNorth);
        }
        return new BoundingBox(snappedWest, snappedSouth, snappedEast, snappedNorth);
    }

    @Override
    public String toString() {
        return String.format(Locale.ROOT, "%.5f,%.5f,%.5f,%.5f", west, south, east, north);
    }

    private static void checkLongitude(double value, String name) {
        if (!(value >= -180 && value <= 180)) {
            throw new IllegalArgumentException(name + " must be between -180 and 180");
        }
    }

    private static void checkLatitude(double value, String name) {
        if (!(value >= -90 && value <= 90)) {
            throw new IllegalArgumentException(name + " must be between -90 and 90");
        }
    }
}
