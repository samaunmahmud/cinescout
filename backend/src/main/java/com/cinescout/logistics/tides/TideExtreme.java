package com.cinescout.logistics.tides;

import java.time.Instant;

/**
 * A high or low water: the moment the tide turns, and the level it reaches.
 *
 * @param at    the turn, to the second
 * @param levelMetres the level at the turn, on the station's datum
 */
public record TideExtreme(Kind kind, Instant at, double levelMetres) {

    public enum Kind {
        /** The tide stops rising. */
        HIGH,
        /** The tide stops falling: the most foreshore there will be. */
        LOW
    }
}
