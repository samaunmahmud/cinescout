package com.cinescout.logistics.tides;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Water level at a place and time, and the high and low waters around it.
 *
 * <p>The level is the sum of the station's constituents, each corrected for the moon's node:
 * <pre>
 *   level(t) = meanLevel + sum over k of  f_k * A_k * cos(V_k(t) + u_k - g_k)
 * </pre>
 * The argument V is recomputed from the astronomical angles at every instant rather than
 * extrapolated from an epoch, so there is no reference time to get wrong and no drift to
 * accumulate over a long prediction.
 *
 * <p>High and low waters are found the way {@code SolarCalculator} finds sunrise: sample the
 * stretch at a fixed step, keep every sample higher or lower than both its neighbours, then
 * bisect around it. Sampling cannot miss a turn that lasts longer than the step, and a tide's
 * shortest turn is a little over six hours, so a one-minute step has a wide margin.
 *
 * <p>Dependency-free on purpose: it compiles and runs with {@code javac} alone, which is how it
 * was checked against the Python reference in {@code tools/tide_reference.py}.
 */
public final class TidePredictor {

    private static final long SAMPLE_SECONDS = 60;
    private static final int REFINE_STEPS = 24; // 60 s halved 24 times: far below a second

    private final TideStation station;

    public TidePredictor(TideStation station) {
        this.station = station;
    }

    /** Water level in metres at {@code at}, on the datum the station's constants use. */
    public double levelMetres(Instant at) {
        TideAstronomy.Angles a = TideAstronomy.angles(at);
        double level = station.meanLevelMetres();
        for (Map.Entry<Constituent, TideStation.Harmonic> e : station.harmonics().entrySet()) {
            Constituent c = e.getKey();
            TideStation.Harmonic h = e.getValue();
            TideAstronomy.Nodal nodal = TideAstronomy.nodal(c, a.node());
            double phase = TideAstronomy.argumentDegrees(c, a) + nodal.u() - h.phaseDegrees();
            level += nodal.f() * h.amplitudeMetres() * Math.cos(Math.toRadians(phase));
        }
        return level;
    }

    /**
     * High and low waters strictly inside {@code from..to}. A turn exactly at either end is left
     * out, because the samples beyond it that would prove it is a turn are not there to be had.
     */
    public List<TideExtreme> extremes(Instant from, Instant to) {
        if (!from.isBefore(to)) {
            throw new IllegalArgumentException("from must be before to");
        }
        long span = Duration.between(from, to).getSeconds();
        int samples = (int) (span / SAMPLE_SECONDS);
        double[] level = new double[samples + 1];
        for (int i = 0; i <= samples; i++) {
            level[i] = levelMetres(from.plusSeconds(i * SAMPLE_SECONDS));
        }
        List<TideExtreme> found = new ArrayList<>();
        for (int i = 1; i < samples; i++) {
            boolean high = level[i] > level[i - 1] && level[i] > level[i + 1];
            boolean low = level[i] < level[i - 1] && level[i] < level[i + 1];
            if (!high && !low) {
                continue;
            }
            Instant lo = from.plusSeconds((i - 1) * SAMPLE_SECONDS);
            Instant hi = from.plusSeconds((i + 1) * SAMPLE_SECONDS);
            Instant turn = refine(lo, hi, high);
            found.add(new TideExtreme(high ? TideExtreme.Kind.HIGH : TideExtreme.Kind.LOW,
                    turn, levelMetres(turn)));
        }
        return List.copyOf(found);
    }

    /** Narrow a bracket around a turn by repeatedly keeping the better of three inner points. */
    private Instant refine(Instant lo, Instant hi, boolean high) {
        for (int step = 0; step < REFINE_STEPS; step++) {
            long quarter = Duration.between(lo, hi).toNanos() / 4;
            if (quarter <= 0) {
                break;
            }
            Instant a = lo.plusNanos(quarter);
            Instant mid = lo.plusNanos(quarter * 2);
            Instant b = lo.plusNanos(quarter * 3);
            Instant best = a;
            double bestLevel = levelMetres(a);
            for (Instant candidate : new Instant[]{mid, b}) {
                double value = levelMetres(candidate);
                if (high ? value > bestLevel : value < bestLevel) {
                    best = candidate;
                    bestLevel = value;
                }
            }
            lo = best.minusNanos(quarter);
            hi = best.plusNanos(quarter);
        }
        return lo.plusNanos(Duration.between(lo, hi).toNanos() / 2);
    }

    public TideStation station() {
        return station;
    }
}
