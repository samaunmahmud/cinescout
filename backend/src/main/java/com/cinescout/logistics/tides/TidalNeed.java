package com.cinescout.logistics.tides;

/**
 * What a scene needs the water to be doing.
 *
 * <p>A tidal location is only a location for part of the day, and which part depends on the shot.
 * A chase across wet sand needs the sea to have gone out; a boat alongside a slipway needs it to
 * have come in. The Port of London Authority defines the Thames foreshore as "the part of the river
 * exposed at low tide", which is the same thought from the other end: the ground the crew stands on
 * only exists between certain hours.
 */
public enum TidalNeed {

    /**
     * The water must be below the level given: dry foreshore, exposed sand, a causeway above water,
     * rocks and pools uncovered. The crew can stand where the sea will later be.
     */
    WATER_OUT,

    /**
     * The water must be above the level given: the sea in frame, a boat afloat, a harbour wall with
     * water against it rather than mud.
     */
    WATER_IN
}
