package com.cinescout.logistics.tides;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Turns a tide prediction into the hours a tidal location can actually be shot.
 *
 * <p>The condition is a level: the water must be below it ({@link TidalNeed#WATER_OUT}) or above it
 * ({@link TidalNeed#WATER_IN}). Where that level sits is a fact about the place rather than about
 * the tide, and the caller supplies it, because only a recce knows how high up the beach the sand
 * stays dry or how much water a boat needs under it.
 *
 * <p>Windows are found the same way {@code SolarCalculator} finds the golden hour: sample the span
 * at a fixed step, take every run of samples that meets the condition, then bisect each edge to the
 * second. A run that is still going at either end of the span is reported clipped to that end,
 * since the rest of it is outside what was asked for.
 */
public final class TideWindows {

    private static final long SAMPLE_SECONDS = 60;
    private static final int REFINE_STEPS = 20;

    private final TidePredictor predictor;

    public TideWindows(TidePredictor predictor) {
        this.predictor = predictor;
    }

    /**
     * Every stretch within {@code from..to} where the water meets {@code need} against
     * {@code thresholdMetres}, on the same datum as the station's constants.
     */
    public List<TideWindow> windows(Instant from, Instant to, TidalNeed need, double thresholdMetres) {
        if (!from.isBefore(to)) {
            throw new IllegalArgumentException("from must be before to");
        }
        int samples = (int) (Duration.between(from, to).getSeconds() / SAMPLE_SECONDS);
        List<TideWindow> found = new ArrayList<>();
        Integer runStart = null;
        for (int i = 0; i <= samples; i++) {
            boolean met = meets(from.plusSeconds(i * SAMPLE_SECONDS), need, thresholdMetres);
            if (met && runStart == null) {
                runStart = i;
            } else if (!met && runStart != null) {
                found.add(build(from, runStart, i, samples, need, thresholdMetres));
                runStart = null;
            }
        }
        if (runStart != null) {
            found.add(build(from, runStart, samples, samples, need, thresholdMetres));
        }
        return List.copyOf(found);
    }

    /**
     * The windows for {@code need} that also fall inside one of {@code lightWindows}, so a scene
     * that needs both the tide and the light is only offered hours that have both. The best moment
     * is recomputed inside the overlap rather than carried over, because the turn of the tide may
     * sit outside it.
     */
    public List<TideWindow> withinLight(List<TideWindow> tideWindows,
                                        List<Span> lightWindows,
                                        TidalNeed need) {
        List<TideWindow> out = new ArrayList<>();
        for (TideWindow tide : tideWindows) {
            for (Span light : lightWindows) {
                Instant start = tide.start().isAfter(light.start()) ? tide.start() : light.start();
                Instant end = tide.end().isBefore(light.end()) ? tide.end() : light.end();
                if (!start.isBefore(end)) {
                    continue;
                }
                out.add(bestWithin(start, end, need));
            }
        }
        return List.copyOf(out);
    }

    private boolean meets(Instant at, TidalNeed need, double threshold) {
        double level = predictor.levelMetres(at);
        return need == TidalNeed.WATER_OUT ? level <= threshold : level >= threshold;
    }

    private TideWindow build(Instant from, int firstMet, int firstUnmet, int samples,
                             TidalNeed need, double threshold) {
        Instant start = from.plusSeconds((long) firstMet * SAMPLE_SECONDS);
        if (firstMet > 0) {
            start = crossing(from.plusSeconds((long) (firstMet - 1) * SAMPLE_SECONDS), start,
                    need, threshold);
        }
        Instant end = from.plusSeconds((long) firstUnmet * SAMPLE_SECONDS);
        if (firstUnmet < samples) {
            end = crossing(from.plusSeconds((long) (firstUnmet - 1) * SAMPLE_SECONDS), end,
                    need, threshold);
        }
        return bestWithin(start, end, need);
    }

    /** Bisect between a sample that meets the condition and one that does not. */
    private Instant crossing(Instant a, Instant b, TidalNeed need, double threshold) {
        boolean aMet = meets(a, need, threshold);
        for (int step = 0; step < REFINE_STEPS; step++) {
            Instant mid = a.plusNanos(Duration.between(a, b).toNanos() / 2);
            if (meets(mid, need, threshold) == aMet) {
                a = mid;
            } else {
                b = mid;
            }
        }
        return (aMet ? b : a).truncatedTo(ChronoUnit.SECONDS);
    }

    /**
     * The moment inside a stretch where the condition holds by the widest margin.
     *
     * <p>If the tide turns inside the stretch, that turn is it, and {@link TidePredictor#extremes}
     * gives it to the second. Otherwise the water is still rising or falling throughout, so the
     * best moment is whichever end is further into the margin.
     */
    private TideWindow bestWithin(Instant start, Instant end, TidalNeed need) {
        boolean wantHigh = need == TidalNeed.WATER_IN;
        TideExtreme.Kind wanted = wantHigh ? TideExtreme.Kind.HIGH : TideExtreme.Kind.LOW;
        Instant best = null;
        double bestLevel = 0;
        for (TideExtreme turn : predictor.extremes(start, end)) {
            if (turn.kind() != wanted) {
                continue;
            }
            if (best == null || (wantHigh ? turn.levelMetres() > bestLevel : turn.levelMetres() < bestLevel)) {
                best = turn.at().truncatedTo(ChronoUnit.SECONDS);
                bestLevel = turn.levelMetres();
            }
        }
        if (best == null) {
            double atStart = predictor.levelMetres(start);
            double atEnd = predictor.levelMetres(end);
            boolean endIsBetter = wantHigh ? atEnd > atStart : atEnd < atStart;
            best = endIsBetter ? end : start;
            bestLevel = endIsBetter ? atEnd : atStart;
        }
        return new TideWindow(start.truncatedTo(ChronoUnit.SECONDS),
                end.truncatedTo(ChronoUnit.SECONDS), best, bestLevel);
    }
}
