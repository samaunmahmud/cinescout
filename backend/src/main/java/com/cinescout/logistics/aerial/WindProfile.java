package com.cinescout.logistics.aerial;

/**
 * The wind at the height a drone actually flies at, from the heights a forecast actually reports.
 *
 * <p>Open-Meteo gives wind speed at 10, 80, 120 and 180 metres above ground, and gusts at 10 metres only
 * (<a href="https://open-meteo.com/en/docs">Open-Meteo forecast API</a>). An aerial unit cares about none of
 * those heights in particular: it cares about the height the shot is flown at. Wind climbs steeply over the
 * first hundred metres, so the 10-metre figure a crew reads off a weather app can be most of a Beaufort force
 * short of what the aircraft meets at 100 metres, which is where a shot gets abandoned.
 *
 * <p>Between two reported heights the speed is interpolated on a logarithm of height:
 *
 * <pre>  v(z) = v1 + (v2 - v1) * ln(z / z1) / ln(z2 / z1)</pre>
 *
 * <p>The surface layer's wind profile is close to logarithmic in height, so interpolating on ln(z) follows the
 * forecast's own levels more faithfully than a straight line would, and never invents a value outside the pair
 * it sits between. Outside the reported heights nothing is extrapolated: below the lowest level and above the
 * highest, that level's own value is returned. Extrapolating down towards the ground is where a log profile
 * misbehaves worst (it runs away to minus infinity at the roughness length), and extrapolating up past 180
 * metres is past anything the Open Category permits anyway.
 *
 * <p>This class holds no state and talks to nothing. It is deliberately dependency-free so the arithmetic can
 * be compiled and checked on its own.
 */
public final class WindProfile {

    /** The heights, in metres above ground, that the forecast reports wind speed at, lowest first. */
    public static final double[] LEVELS = {10, 80, 120, 180};

    private WindProfile() {
    }

    /**
     * The wind speed at {@code heightMeters}, interpolated from the reported levels.
     *
     * @param levelSpeeds speeds at {@link #LEVELS}, in the same order and units; an entry may be null where the
     *                    forecast did not report that level
     * @param heightMeters height above ground, greater than zero
     * @return the speed in the units given, or null if no level was reported
     * @throws IllegalArgumentException if {@code levelSpeeds} is not one entry per level, if a speed is negative
     *                                  or not finite, or if {@code heightMeters} is not a positive finite number
     */
    public static Double at(Double[] levelSpeeds, double heightMeters) {
        if (levelSpeeds == null || levelSpeeds.length != LEVELS.length) {
            throw new IllegalArgumentException("expected " + LEVELS.length + " level speeds");
        }
        if (!Double.isFinite(heightMeters) || heightMeters <= 0) {
            throw new IllegalArgumentException("height must be a positive number of metres, was " + heightMeters);
        }
        for (Double speed : levelSpeeds) {
            if (speed != null && (!Double.isFinite(speed) || speed < 0)) {
                throw new IllegalArgumentException("wind speed must be zero or more, was " + speed);
            }
        }

        int below = -1;
        int above = -1;
        for (int i = 0; i < LEVELS.length; i++) {
            if (levelSpeeds[i] == null) {
                continue;
            }
            if (LEVELS[i] <= heightMeters) {
                below = i;
            } else if (above < 0) {
                above = i;
            }
        }

        if (below < 0 && above < 0) {
            return null;
        }
        if (below < 0) {
            // Below the lowest level the forecast reported: hold that level's value rather than extrapolate down.
            return levelSpeeds[above];
        }
        if (above < 0 || LEVELS[below] == heightMeters) {
            // At or above the highest reported level, or exactly on a level.
            return levelSpeeds[below];
        }
        double z1 = LEVELS[below];
        double z2 = LEVELS[above];
        double v1 = levelSpeeds[below];
        double v2 = levelSpeeds[above];
        double fraction = Math.log(heightMeters / z1) / Math.log(z2 / z1);
        return v1 + (v2 - v1) * fraction;
    }

    /**
     * What the gusts at {@code heightMeters} are likely to reach, derived rather than forecast.
     *
     * <p>The forecast reports gusts at 10 metres only. The 10-metre gust factor (gust divided by mean wind) is
     * carried up to the flight height and applied to the mean wind there. Gust factor in fact falls with height
     * as turbulence weakens, so holding the surface factor overstates the gusts aloft: for a go/no-go that is
     * the safe direction to be wrong in, but it is an estimate and is labelled as one everywhere it is shown.
     *
     * @return the estimated gust speed, or null if either input is missing or the mean wind at 10 m is zero
     */
    public static Double gustAt(Double speed10m, Double gust10m, Double speedAtHeight) {
        if (speed10m == null || gust10m == null || speedAtHeight == null || speed10m <= 0) {
            return null;
        }
        double factor = gust10m / speed10m;
        if (factor < 1) {
            // A reported gust below the mean wind is not a gust; treat the mean as the peak.
            factor = 1;
        }
        return speedAtHeight * factor;
    }
}
