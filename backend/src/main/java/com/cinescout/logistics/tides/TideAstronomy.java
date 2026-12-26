package com.cinescout.logistics.tides;

import java.time.Instant;

/**
 * The astronomy behind a tide prediction: where the sun and moon are, how fast each tidal
 * constituent turns, and the slow 18.61-year wobble of the moon's orbital plane.
 *
 * <p>A tide is the sum of a fixed set of cosine waves, each with a speed fixed by astronomy and an
 * amplitude and phase fixed by the shape of the coast. This class supplies the astronomy; the coast
 * is {@link TideStation}, and {@link TidePredictor} adds them up.
 *
 * <p>Each constituent's speed comes from its Doodson numbers: six small integers saying how many
 * turns of each astronomical angle make up one turn of that constituent. The speeds this produces
 * were checked against the constituent table shipped with UTide, which is not ours, and agree to
 * better than 2e-10 cycles per hour (see {@code tools/tide_reference.py}).
 *
 * <p>Mean elements are Meeus, <i>Astronomical Algorithms</i> 2nd ed., ch. 22 and 47. The nodal
 * corrections are Schureman's standard approximations for the main constituents, which is why only
 * those constituents are offered: adding one means adding its correction, not just its speed.
 *
 * <p>No external service and no library: this compiles and runs on its own.
 */
public final class TideAstronomy {

    /** Rates of the six astronomical angles, degrees per mean solar hour. */
    private static final double RATE_TAU = 14.49205212;
    private static final double RATE_S = 0.54901650;
    private static final double RATE_H = 0.04106864;
    private static final double RATE_P = 0.00464183;
    private static final double RATE_NP = 0.00220641;
    private static final double RATE_P1 = 0.00000196;

    private TideAstronomy() {
    }

    /** The astronomical angles at an instant, in degrees. */
    public record Angles(double tau, double s, double h, double p, double nPrime, double p1, double node) {
    }

    /**
     * Mean longitudes at {@code at}: lunar time, moon, sun, lunar perigee, the negative of the
     * ascending node, and solar perigee, plus the node itself for the nodal corrections.
     */
    public static Angles angles(Instant at) {
        double jd = at.getEpochSecond() / 86400.0 + 2440587.5;
        double t = (jd - 2451545.0) / 36525.0;
        double s = 218.3164477 + 481267.88123421 * t - 0.0015786 * t * t;
        double h = 280.46646 + 36000.76983 * t + 0.0003032 * t * t;
        double p = 83.3532465 + 4069.0137287 * t - 0.01032 * t * t;
        double node = 125.0445479 - 1934.1362891 * t + 0.0020754 * t * t;
        double p1 = 282.937348 + 1.71946 * t + 0.00045962 * t * t;
        double hours = (jd - Math.floor(jd - 0.5) - 0.5) * 24.0;
        double tau = 15.0 * hours + h - s;
        return new Angles(tau, s, h, p, -node, p1, node);
    }

    /** A constituent's speed in degrees per mean solar hour. */
    public static double speedDegreesPerHour(Constituent c) {
        int[] d = c.doodson();
        return d[0] * RATE_TAU + d[1] * RATE_S + d[2] * RATE_H
                + d[3] * RATE_P + d[4] * RATE_NP + d[5] * RATE_P1;
    }

    /** A constituent's equilibrium argument V, in degrees, at the moment described by {@code a}. */
    public static double argumentDegrees(Constituent c, Angles a) {
        int[] d = c.doodson();
        return d[0] * a.tau() + d[1] * a.s() + d[2] * a.h()
                + d[3] * a.p() + d[4] * a.nPrime() + d[5] * a.p1();
    }

    /**
     * The nodal correction for a constituent: {@code f} multiplies its amplitude and {@code u} is
     * added to its phase. Both follow the moon's node round its 18.61-year circuit, so a prediction
     * that leaves them out drifts by up to about 4% on M2 and nearly 30% on K2.
     */
    public static Nodal nodal(Constituent c, double nodeDegrees) {
        double n = Math.toRadians(nodeDegrees);
        return switch (c) {
            case M2, N2 -> new Nodal(
                    1.0004 - 0.0373 * Math.cos(n) + 0.0002 * Math.cos(2 * n),
                    -2.14 * Math.sin(n));
            case S2, P1 -> new Nodal(1.0, 0.0);
            case K2 -> new Nodal(
                    1.0241 + 0.2863 * Math.cos(n) + 0.0083 * Math.cos(2 * n) - 0.0015 * Math.cos(3 * n),
                    -17.74 * Math.sin(n) + 0.68 * Math.sin(2 * n) - 0.04 * Math.sin(3 * n));
            case K1 -> new Nodal(
                    1.0060 + 0.1150 * Math.cos(n) - 0.0088 * Math.cos(2 * n) + 0.0006 * Math.cos(3 * n),
                    -8.86 * Math.sin(n) + 0.68 * Math.sin(2 * n) - 0.07 * Math.sin(3 * n));
            case O1, Q1 -> new Nodal(
                    1.0089 + 0.1871 * Math.cos(n) - 0.0147 * Math.cos(2 * n) + 0.0014 * Math.cos(3 * n),
                    10.80 * Math.sin(n) - 1.34 * Math.sin(2 * n) + 0.19 * Math.sin(3 * n));
            // Shallow-water constituents follow the tide that drives them.
            case M4 -> {
                Nodal m2 = nodal(Constituent.M2, nodeDegrees);
                yield new Nodal(m2.f() * m2.f(), 2 * m2.u());
            }
            case MS4 -> nodal(Constituent.M2, nodeDegrees);
        };
    }

    /** The amplitude factor and phase correction owed to the moon's node. */
    public record Nodal(double f, double u) {
    }
}
