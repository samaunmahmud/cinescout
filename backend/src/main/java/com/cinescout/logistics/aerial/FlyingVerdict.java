package com.cinescout.logistics.aerial;

/** Whether an hour's wind at the flight height leaves the aircraft able to work. */
public enum FlyingVerdict {

    /** Comfortably inside the aircraft's published limit. */
    FLYABLE,
    /** Inside the limit but with little in reserve once gusts are allowed for: plan a fallback. */
    MARGINAL,
    /** At or beyond the published limit at the flight height, or too strong to take off and land in. */
    GROUNDED;

    /** The worse of two verdicts, so a day is judged by its worst hour. */
    public FlyingVerdict worse(FlyingVerdict other) {
        return other == null || ordinal() >= other.ordinal() ? this : other;
    }
}
