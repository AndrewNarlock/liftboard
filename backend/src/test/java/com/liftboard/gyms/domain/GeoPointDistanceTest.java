package com.liftboard.gyms.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

/** The distance used by the "logged far from the gym" check. */
class GeoPointDistanceTest {

    @Test
    void samePointIsZero() {
        GeoPoint p = new GeoPoint(47.25, -122.45);
        assertThat(p.distanceMeters(p)).isZero();
    }

    @Test
    void knownDistancesAreClose() {
        // One degree of latitude is about 111.2 km everywhere.
        assertThat(new GeoPoint(0, 0).distanceMeters(new GeoPoint(1, 0))).isCloseTo(111_195, within(50.0));
        // Tacoma to Seattle, roughly 39.5 km between these points.
        assertThat(new GeoPoint(47.2529, -122.4443).distanceMeters(new GeoPoint(47.6062, -122.3321)))
                .isCloseTo(40_060, within(400.0));
    }

    @Test
    void theThreeHundredMetreThresholdIsMeasurable() {
        GeoPoint gym = new GeoPoint(47.25, -122.45);
        // 0.0027 degrees of latitude is about 300 m.
        assertThat(gym.distanceMeters(new GeoPoint(47.2520, -122.45))).isLessThan(300);
        assertThat(gym.distanceMeters(new GeoPoint(47.2530, -122.45))).isGreaterThan(300);
    }

    @Test
    void worksAcrossLongitude180AndIsSymmetric() {
        GeoPoint east = new GeoPoint(10, 179.999);
        GeoPoint west = new GeoPoint(10, -179.999);
        assertThat(east.distanceMeters(west)).isLessThan(300);
        assertThat(east.distanceMeters(west)).isEqualTo(west.distanceMeters(east));
    }
}
