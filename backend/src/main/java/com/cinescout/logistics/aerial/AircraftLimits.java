package com.cinescout.logistics.aerial;

/**
 * What the aerial unit's aircraft can take, and how high the shot is flown.
 *
 * <p>The wind limits are the manufacturer's published figures, in km/h. Manufacturers publish them in m/s and
 * measure them in still conditions at sea level with nothing bolted on: DJI's own note on the Inspire 3 is that
 * the figures are "for reference only". They are a ceiling to plan under, not a promise, which is why this
 * record is the user's to set rather than a table shipped with the app.
 *
 * @param aircraft        what the unit is flying, for the report to name; may be null
 * @param inFlightKmh     the published in-flight wind limit
 * @param takeoffKmh      the published limit for taking off and landing, usually the lower of the two
 * @param heightMeters    the height above ground the shot is flown at
 */
public record AircraftLimits(String aircraft, double inFlightKmh, double takeoffKmh, int heightMeters) {

    /**
     * The Open Category's height ceiling in metres: 120 m (400 ft) above the surface. Both the production and
     * the local-authority drone guidance published by Filming in England state it, as does the CAA Drone Code.
     */
    public static final int OPEN_CATEGORY_CEILING_METERS = 120;

    /** How much of the in-flight limit a shot may reach before the hour counts as marginal rather than flyable. */
    public static final double MARGINAL_FRACTION = 0.8;

    public AircraftLimits {
        if (!Double.isFinite(inFlightKmh) || inFlightKmh <= 0) {
            throw new IllegalArgumentException("in-flight wind limit must be a positive speed in km/h");
        }
        if (!Double.isFinite(takeoffKmh) || takeoffKmh <= 0) {
            throw new IllegalArgumentException("take-off wind limit must be a positive speed in km/h");
        }
        if (heightMeters <= 0 || heightMeters > 180) {
            // 180 m is the highest level the forecast reports, so nothing above it can be read rather than guessed.
            throw new IllegalArgumentException("flight height must be between 1 and 180 metres, was " + heightMeters);
        }
        if (aircraft != null && aircraft.isBlank()) {
            aircraft = null;
        }
    }

    /** Whether this shot is flown above the Open Category's 120 m ceiling. */
    public boolean aboveOpenCategoryCeiling() {
        return heightMeters > OPEN_CATEGORY_CEILING_METERS;
    }

    /** The speed at which an hour stops being comfortably flyable. */
    public double marginalKmh() {
        return inFlightKmh * MARGINAL_FRACTION;
    }
}
