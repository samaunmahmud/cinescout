package com.cinescout.logistics.shadow;

import com.cinescout.logistics.GeoPoint;

import java.util.List;

/** Builds squares a known number of metres from a spot, so a test can work the answer out by hand. */
final class Buildings {

    static final GeoPoint SPOT = new GeoPoint(51.5074, -0.1278);

    private Buildings() {
    }

    /** A point {@code east} and {@code north} of {@link #SPOT}, in metres. */
    static GeoPoint at(double east, double north) {
        return new GeoPoint(SPOT.latitude() + north / 111_320.0,
                SPOT.longitude() + east / (111_320.0 * Math.cos(Math.toRadians(SPOT.latitude()))));
    }

    /** A square building of {@code size} metres a side, centred {@code east} and {@code north} of the spot. */
    static Building square(String name, double east, double north, double size, double height) {
        return new Building(name, List.of(
                at(east - size / 2, north - size / 2),
                at(east + size / 2, north - size / 2),
                at(east + size / 2, north + size / 2),
                at(east - size / 2, north + size / 2)), height, 0, false);
    }
}
