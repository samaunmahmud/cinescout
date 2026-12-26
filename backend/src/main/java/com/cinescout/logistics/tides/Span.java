package com.cinescout.logistics.tides;

import java.time.Instant;

/**
 * A plain stretch of time, used for the windows a tide window is crossed with: the light on the
 * day, the hours a permit allows, the crew's working day.
 *
 * <p>It exists so those callers do not have to pass bare pairs of instants, which the compiler
 * cannot tell apart from a list of instants.
 */
public record Span(Instant start, Instant end) {

    public Span {
        if (start == null || end == null || !start.isBefore(end)) {
            throw new IllegalArgumentException("a span must start before it ends");
        }
    }
}
