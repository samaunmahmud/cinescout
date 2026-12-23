package com.cinescout.logistics.shadow;

import com.cinescout.logistics.GeoPoint;

import java.util.List;
import java.util.Optional;

/**
 * Whether the buildings around a spot put it in shade, given where the sun is.
 *
 * <p>Look along the ray from the spot towards the sun. The first time that ray crosses a building's
 * outline, at a distance d, the building blocks the sun if its top is higher than d × tan(elevation):
 * the line of sight to the sun passes through it. Nothing else about the building matters, so no shadow
 * polygons have to be drawn or merged.
 *
 * <p>Distances are worked out on a flat plane through the spot, in metres east and north, which is right
 * to a few centimetres over the couple of hundred metres that can shade it. The ground is taken as level:
 * a hill behind the venue is not modelled, and neither is a tree.
 */
public final class ShadowCalculator {

    /** Metres per degree of latitude (WGS 84 mean). */
    private static final double METERS_PER_DEGREE = 111_320;
    /** Below this the sun is too low to call anything "sun on the spot": it is twilight, not light. */
    static final double MIN_USEFUL_ELEVATION = 0.5;

    private ShadowCalculator() {
    }

    /** A building between the spot and the sun, and how much of the sun's way it blocks. */
    public record Blocker(Building building, double distanceMeters, double neededHeightMeters) {
    }

    /**
     * The nearest building that stands between {@code spot} and the sun, or empty when the sun reaches it.
     *
     * @param azimuth   the sun's bearing in degrees clockwise from true north
     * @param elevation the sun's height above the horizon in degrees
     */
    public static Optional<Blocker> blocker(GeoPoint spot, List<Building> buildings, double azimuth, double elevation) {
        if (elevation < MIN_USEFUL_ELEVATION) {
            return Optional.empty(); // the sun is down: nothing to block
        }
        double eastStep = Math.sin(Math.toRadians(azimuth));
        double northStep = Math.cos(Math.toRadians(azimuth));
        double rise = Math.tan(Math.toRadians(elevation));

        Blocker nearest = null;
        for (Building building : buildings) {
            Double distance = firstCrossing(spot, building, eastStep, northStep);
            if (distance == null) {
                continue;
            }
            double needed = distance * rise;
            // A structure that starts above the ground (a bridge) only blocks what passes under its top
            // and over its underside.
            if (building.heightMeters() <= needed || building.minHeightMeters() > needed) {
                continue;
            }
            if (nearest == null || distance < nearest.distanceMeters()) {
                nearest = new Blocker(building, distance, needed);
            }
        }
        return Optional.ofNullable(nearest);
    }

    /** How far along the ray the outline is first crossed, in metres, or null if it never is. */
    private static Double firstCrossing(GeoPoint spot, Building building, double eastStep, double northStep) {
        List<GeoPoint> outline = building.outline();
        if (outline.size() < 2) {
            return null;
        }
        double scaleEast = METERS_PER_DEGREE * Math.cos(Math.toRadians(spot.latitude()));
        double nearest = Double.MAX_VALUE;
        double[] from = offset(outline.getLast(), spot, scaleEast);
        for (GeoPoint corner : outline) {
            double[] to = offset(corner, spot, scaleEast);
            Double distance = crossing(from, to, eastStep, northStep);
            if (distance != null && distance < nearest) {
                nearest = distance;
            }
            from = to;
        }
        return nearest == Double.MAX_VALUE ? null : nearest;
    }

    /**
     * Where the ray from the origin crosses the wall from {@code from} to {@code to}, as a distance along
     * the ray, or null when it does not cross it in front of the spot.
     */
    private static Double crossing(double[] from, double[] to, double eastStep, double northStep) {
        double wallEast = to[0] - from[0];
        double wallNorth = to[1] - from[1];
        double denominator = wallEast * northStep - wallNorth * eastStep;
        if (Math.abs(denominator) < 1e-12) {
            return null; // the wall runs along the ray
        }
        double alongWall = (eastStep * from[1] - northStep * from[0]) / denominator;
        if (alongWall < 0 || alongWall > 1) {
            return null; // the crossing is past one end of the wall
        }
        double east = from[0] + alongWall * wallEast;
        double north = from[1] + alongWall * wallNorth;
        double alongRay = east * eastStep + north * northStep;
        return alongRay <= 0 ? null : Math.hypot(east, north);
    }

    /** A point as metres east and north of the spot. */
    private static double[] offset(GeoPoint point, GeoPoint spot, double scaleEast) {
        return new double[] {
                (point.longitude() - spot.longitude()) * scaleEast,
                (point.latitude() - spot.latitude()) * METERS_PER_DEGREE
        };
    }
}
