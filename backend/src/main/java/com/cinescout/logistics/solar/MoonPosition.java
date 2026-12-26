package com.cinescout.logistics.solar;

import java.time.OffsetDateTime;

/**
 * Where the moon is at one moment, seen from the venue.
 *
 * @param at       the moment, in the location's local time
 * @param azimuth  compass bearing of the moon in degrees, clockwise from true north (90 east, 180 south)
 * @param altitude degrees above the horizon (negative below it), geocentric and before refraction
 * @param compass  the bearing as one of eight compass points ("SW")
 * @param text     the position in words: "Moon from SW (225°), 18° high at 23:00"
 */
public record MoonPosition(OffsetDateTime at, double azimuth, double altitude, String compass, String text) {

    static MoonPosition of(OffsetDateTime at, double azimuth, double altitude) {
        double bearing = Math.round(azimuth * 10) / 10.0;
        double height = Math.round(altitude * 10) / 10.0;
        String compass = SunPosition.compass(bearing);
        String clock = "%02d:%02d".formatted(at.getHour(), at.getMinute());
        long degrees = Math.round(bearing) % 360;
        long high = Math.round(height);
        String text = high >= 0
                ? "Moon from %s (%d°), %d° high at %s".formatted(compass, degrees, high, clock)
                : "Moon %d° below the horizon (%s, %d°) at %s".formatted(-high, compass, degrees, clock);
        return new MoonPosition(at, bearing, height, compass, text);
    }
}
