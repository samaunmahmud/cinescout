package com.cinescout.logistics.tides;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The hours a tidal location can actually be shot.
 *
 * <p>The windows are checked against a brute-force scan at one-second steps, which is the same
 * answer arrived at without any sampling or bisecting, so a mistake in the refinement shows up.
 */
class TideWindowsTest {

    private final WorkedExample example = WorkedExample.load();
    private final TidePredictor predictor = new TidePredictor(example.station());
    private final TideWindows windows = new TideWindows(predictor);
    private final Instant from = example.seriesStart();
    private final Instant to = from.plus(Duration.ofHours(48));

    /** The same question answered by scanning every second, with nothing clever in between. */
    private List<Instant[]> bruteForce(TidalNeed need, double threshold) {
        List<Instant[]> found = new java.util.ArrayList<>();
        Instant runStart = null;
        long seconds = Duration.between(from, to).getSeconds();
        for (long i = 0; i <= seconds; i++) {
            Instant at = from.plusSeconds(i);
            double level = predictor.levelMetres(at);
            boolean met = need == TidalNeed.WATER_OUT ? level <= threshold : level >= threshold;
            if (met && runStart == null) {
                runStart = at;
            } else if (!met && runStart != null) {
                found.add(new Instant[]{runStart, at.minusSeconds(1)});
                runStart = null;
            }
        }
        if (runStart != null) {
            found.add(new Instant[]{runStart, to});
        }
        return found;
    }

    @Test
    void windowsAgreeWithASecondBySecondScan() {
        for (double threshold : new double[]{2.0, 4.1, 6.0}) {
            for (TidalNeed need : TidalNeed.values()) {
                List<TideWindow> got = windows.windows(from, to, need, threshold);
                List<Instant[]> brute = bruteForce(need, threshold);

                assertThat(got).as("%s at %s m: window count", need, threshold).hasSameSizeAs(brute);
                for (int i = 0; i < got.size(); i++) {
                    assertThat(Math.abs(Duration.between(brute.get(i)[0], got.get(i).start()).getSeconds()))
                            .as("%s at %s m: start of window %d", need, threshold, i)
                            .isLessThanOrEqualTo(1);
                    assertThat(Math.abs(Duration.between(brute.get(i)[1], got.get(i).end()).getSeconds()))
                            .as("%s at %s m: end of window %d", need, threshold, i)
                            .isLessThanOrEqualTo(1);
                }
            }
        }
    }

    /** Water out and water in are opposites, so between them they must cover the whole span once. */
    @Test
    void theTwoNeedsTileTheSpanBetweenThem() {
        double threshold = 4.1;
        long covered = 0;
        for (TidalNeed need : TidalNeed.values()) {
            for (TideWindow window : windows.windows(from, to, need, threshold)) {
                covered += window.length().getSeconds();
            }
        }

        // The two sets share only their instantaneous edges, so the total is the span plus a
        // second or two of rounding at each crossing.
        long span = Duration.between(from, to).getSeconds();
        assertThat(covered).isBetween(span, span + 20);
    }

    @Test
    void theBestMomentIsTheTurnOfTheTideWhenTheTurnIsInsideTheWindow() {
        List<TideWindow> out = windows.windows(from, to, TidalNeed.WATER_OUT, 2.0);
        List<TideExtreme> lows = predictor.extremes(from, to).stream()
                .filter(e -> e.kind() == TideExtreme.Kind.LOW).toList();

        assertThat(out).isNotEmpty();
        for (TideWindow window : out) {
            assertThat(window.bestLevelMetres()).isLessThanOrEqualTo(2.0);
            boolean matchesALowWater = lows.stream().anyMatch(low ->
                    Math.abs(Duration.between(low.at(), window.bestMoment()).getSeconds()) <= 1);
            boolean sitsAtAnEdge =
                    window.bestMoment().equals(window.start()) || window.bestMoment().equals(window.end());
            assertThat(matchesALowWater || sitsAtAnEdge)
                    .as("best moment %s in %s..%s", window.bestMoment(), window.start(), window.end())
                    .isTrue();
        }
    }

    @Test
    void aHigherThresholdCanOnlyLengthenTheWaterOutWindows() {
        long low = totalSeconds(windows.windows(from, to, TidalNeed.WATER_OUT, 2.0));
        long middle = totalSeconds(windows.windows(from, to, TidalNeed.WATER_OUT, 4.1));
        long high = totalSeconds(windows.windows(from, to, TidalNeed.WATER_OUT, 6.0));

        assertThat(low).isLessThan(middle);
        assertThat(middle).isLessThan(high);
    }

    @Test
    void aThresholdNoTideReachesGivesNoWindowsAtAll() {
        assertThat(windows.windows(from, to, TidalNeed.WATER_OUT, -100)).isEmpty();
        assertThat(windows.windows(from, to, TidalNeed.WATER_IN, 100)).isEmpty();
    }

    @Test
    void aThresholdTheTideNeverLeavesGivesOneWindowCoveringEverything() {
        List<TideWindow> all = windows.windows(from, to, TidalNeed.WATER_OUT, 100);

        assertThat(all).hasSize(1);
        assertThat(all.get(0).start()).isEqualTo(from);
        assertThat(all.get(0).end()).isEqualTo(to);
    }

    /** A scene that needs the sand dry and the sun up can only be shot where the two overlap. */
    @Test
    void crossingTheTideWithTheLightLeavesOnlyHoursThatHaveBoth() {
        List<TideWindow> tide = windows.windows(from, to, TidalNeed.WATER_OUT, 2.0);
        Instant lightStart = from.plus(Duration.ofHours(5));
        Instant lightEnd = from.plus(Duration.ofHours(21));

        List<TideWindow> both = windows.withinLight(tide,
                List.of(new Span(lightStart, lightEnd)), TidalNeed.WATER_OUT);

        assertThat(both).isNotEmpty();
        for (TideWindow window : both) {
            assertThat(window.start()).isAfterOrEqualTo(lightStart);
            assertThat(window.end()).isBeforeOrEqualTo(lightEnd);
            assertThat(window.bestLevelMetres()).isLessThanOrEqualTo(2.0);
            assertThat(window.bestMoment()).isBetween(window.start(), window.end());
        }
        // The first window of the fixture's two days starts before dawn, so crossing must drop it.
        assertThat(both.size()).isLessThan(tide.size());
    }

    @Test
    void noOverlapWithTheLightLeavesNothing() {
        List<TideWindow> tide = windows.windows(from, to, TidalNeed.WATER_OUT, 2.0);
        Instant far = to.plus(Duration.ofDays(10));

        assertThat(windows.withinLight(tide,
                List.of(new Span(far, far.plus(Duration.ofHours(2)))), TidalNeed.WATER_OUT))
                .isEmpty();
    }

    @Test
    void atLeastAnswersWhetherAWindowIsWorthTakingAUnitTo() {
        TideWindow window = windows.windows(from, to, TidalNeed.WATER_OUT, 2.0).get(0);

        assertThat(window.atLeast(Duration.ofMinutes(30))).isTrue();
        assertThat(window.atLeast(Duration.ofDays(1))).isFalse();
    }

    @Test
    void aBackwardsSpanIsRefused() {
        assertThatThrownBy(() -> windows.windows(to, from, TidalNeed.WATER_OUT, 2.0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new TideWindow(to, from, to, 1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static long totalSeconds(List<TideWindow> windows) {
        long total = 0;
        for (TideWindow window : windows) {
            total += window.length().getSeconds();
        }
        return total;
    }
}
