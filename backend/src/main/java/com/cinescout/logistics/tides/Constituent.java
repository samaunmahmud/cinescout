package com.cinescout.logistics.tides;

/**
 * The tidal constituents this engine knows, each with its Doodson numbers.
 *
 * <p>The set is deliberately small. These ten carry nearly all of the tide on the north-west
 * European shelf: the two semidiurnal pair M2 and S2 give the twice-daily rise and the
 * spring-neap cycle between them, N2 and K2 refine it, the four diurnals matter where the tide
 * is not purely semidiurnal, and M4 and MS4 are the shallow-water overtides that make an estuary
 * flood faster than it ebbs.
 *
 * <p>Adding one means adding its nodal correction to {@link TideAstronomy#nodal}, which is why the
 * switch there is exhaustive over this enum: the compiler refuses a constituent with no correction
 * rather than letting it predict silently without one.
 *
 * @see <a href="https://doi.org/10.25607/OBP-1266">IOC, Manual on Sea Level Measurement and
 *      Interpretation, Vol. 4, on harmonic analysis</a>
 */
public enum Constituent {

    /** Principal lunar semidiurnal: the main twice-a-day tide. */
    M2(2, 0, 0, 0, 0, 0),
    /** Principal solar semidiurnal: beats against M2 to give springs and neaps. */
    S2(2, 2, -2, 0, 0, 0),
    /** Larger lunar elliptic semidiurnal: the moon's orbit is not a circle. */
    N2(2, -1, 0, 1, 0, 0),
    /** Lunisolar semidiurnal. */
    K2(2, 2, 0, 0, 0, 0),
    /** Lunisolar diurnal. */
    K1(1, 1, 0, 0, 0, 0),
    /** Principal lunar diurnal. */
    O1(1, -1, 0, 0, 0, 0),
    /** Principal solar diurnal. */
    P1(1, 1, -2, 0, 0, 0),
    /** Larger lunar elliptic diurnal. */
    Q1(1, -2, 0, 1, 0, 0),
    /** Shallow-water overtide of M2: the ebb and flood stop being symmetrical. */
    M4(4, 0, 0, 0, 0, 0),
    /** Shallow-water compound of M2 and S2. */
    MS4(4, 2, -2, 0, 0, 0);

    private final int[] doodson;

    Constituent(int tau, int s, int h, int p, int nPrime, int p1) {
        this.doodson = new int[]{tau, s, h, p, nPrime, p1};
    }

    /** The six Doodson numbers: turns of lunar time, moon, sun, perigee, node and solar perigee. */
    public int[] doodson() {
        return doodson.clone();
    }
}
