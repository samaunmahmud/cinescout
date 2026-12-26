package com.cinescout.logistics.shadow;

import com.cinescout.logistics.GeoPoint;
import reactor.core.publisher.Mono;

import java.util.List;

/** Where the buildings near a venue come from. */
public interface BuildingsClient {

    /** Every building within {@link #radiusMeters()} of the point that says how tall it is. */
    Mono<List<Building>> around(GeoPoint point);

    /** How far around the venue buildings are fetched. */
    int radiusMeters();

    /** The credit the data's licence requires. */
    String attribution();
}
