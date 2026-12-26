package com.cinescout.logistics.tides;

import java.time.Duration;
import java.time.Instant;

/**
 * A stretch of time when the water is where the shot needs it.
 *
 * @param start     when the condition is first met
 * @param end       when it stops being met
 * @param bestMoment the turn of the tide inside the window: the lowest water for
 *                  {@link TidalNeed#WATER_OUT}, the highest for {@link TidalNeed#WATER_IN}. This is
 *                  the middle of the margin, not the middle of the clock, so it is where to put the
 *                  shot that most needs the condition to hold.
 * @param bestLevelMetres the level at {@code bestMoment}
 */
public record TideWindow(Instant start, Instant end, Instant bestMoment, double bestLevelMetres) {

    public TideWindow {
        if (start == null || end == null || !start.isBefore(end)) {
            throw new IllegalArgumentException("a window must start before it ends");
        }
    }

    public Duration length() {
        return Duration.between(start, end);
    }

    /** Whether the window is long enough to be worth taking a unit to. */
    public boolean atLeast(Duration needed) {
        return length().compareTo(needed) >= 0;
    }
}
