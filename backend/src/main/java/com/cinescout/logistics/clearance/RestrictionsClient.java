package com.cinescout.logistics.clearance;

import com.cinescout.logistics.GeoPoint;
import com.cinescout.logistics.clearance.ClearanceCheck.Restriction;
import reactor.core.publisher.Mono;

import java.util.List;

/** The height, width and weight limits along a route, behind a provider-neutral interface. */
public interface RestrictionsClient {

    /** @param route the drive on the ground, in order. An empty route finds nothing. */
    Mono<List<Restriction>> along(List<GeoPoint> route);

    String attribution();
}
