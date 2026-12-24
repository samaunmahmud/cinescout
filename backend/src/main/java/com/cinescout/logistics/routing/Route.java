package com.cinescout.logistics.routing;

import com.cinescout.logistics.GeoPoint;

import java.util.List;

/**
 * A drive between two points: how far by road, how long without traffic, and the roads it goes
 * along.
 *
 * @param shape the route on the ground, simplified. Empty when the provider did not send it, which
 *              is not the same as a route with no shape, so anything reading it has to say which
 */
public record Route(double distanceMeters, double durationSeconds, List<GeoPoint> shape) {

    public Route(double distanceMeters, double durationSeconds) {
        this(distanceMeters, durationSeconds, List.of());
    }

    public Route {
        shape = shape == null ? List.of() : List.copyOf(shape);
    }
}
