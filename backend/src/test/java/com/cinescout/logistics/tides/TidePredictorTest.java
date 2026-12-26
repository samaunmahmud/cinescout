package com.cinescout.logistics.tides;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Holds the Java predictor to the Python reference in {@code tools/tide_reference.py}.
 *
 * <p>The reference was written first and checked against UTide's own constituent table, so this is
 * a comparison with something that was not written here, not the code agreeing with itself. CI
 * reruns the Python, so the two cannot drift apart unnoticed.
 */
class TidePredictorTest {

    /**
     * The fixture rounds its levels to six decimals, so the two can differ by half a micrometre
     * for that reason alone. Anything larger is a real disagreement.
     */
    private static final double LEVEL_TOLERANCE_METRES = 1e-6;

    private final WorkedExample example = WorkedExample.load();

    @Test
    void levelsMatchThePythonReferenceAcrossTwoDays() {
        TidePredictor predictor = new TidePredictor(example.station());

        double worst = 0;
        for (WorkedExample.Level level : example.series()) {
            worst = Math.max(worst, Math.abs(predictor.levelMetres(level.at()) - level.metres()));
        }

        assertThat(example.series()).hasSize(289);
        assertThat(worst).as("worst level difference against the Python reference")
                .isLessThan(LEVEL_TOLERANCE_METRES);
    }

    @Test
    void highAndLowWatersMatchThePythonReference() {
        TidePredictor predictor = new TidePredictor(example.station());
        Instant from = example.seriesStart();

        List<TideExtreme> got = predictor.extremes(from, from.plus(Duration.ofHours(48)));
        List<TideExtreme> expected = example.extremes();

        assertThat(got).hasSameSizeAs(expected);
        for (int i = 0; i < got.size(); i++) {
            assertThat(got.get(i).kind()).isEqualTo(expected.get(i).kind());
            long secondsApart = Math.abs(Duration.between(expected.get(i).at(), got.get(i).at()).getSeconds());
            assertThat(secondsApart).as("turn %d: %s vs %s", i, got.get(i).at(), expected.get(i).at())
                    .isLessThanOrEqualTo(1);
            assertThat(got.get(i).levelMetres())
                    .isCloseTo(expected.get(i).levelMetres(), org.assertj.core.data.Offset.offset(1e-6));
        }
    }

    /**
     * The tolerance above is only worth having if it has been seen to fail. Moving M2's phase by a
     * hundredth of a degree is far too small to see on a chart and must still break the comparison.
     */
    @Test
    void theLevelToleranceBitesWhenAConstituentIsNudged() {
        Map<Constituent, TideStation.Harmonic> nudged = new EnumMap<>(example.station().harmonics());
        TideStation.Harmonic m2 = nudged.get(Constituent.M2);
        nudged.put(Constituent.M2, new TideStation.Harmonic(m2.amplitudeMetres(), m2.phaseDegrees() + 0.01));
        TidePredictor wrong = new TidePredictor(new TideStation(example.station().meanLevelMetres(), nudged));

        double worst = 0;
        for (WorkedExample.Level level : example.series()) {
            worst = Math.max(worst, Math.abs(wrong.levelMetres(level.at()) - level.metres()));
        }

        assertThat(worst).as("a 0.01 degree phase error must exceed the tolerance")
                .isGreaterThan(LEVEL_TOLERANCE_METRES);
    }

    @Test
    void aSemidiurnalTideTurnsRoughlyEverySixHoursAndAQuarter() {
        TidePredictor predictor = new TidePredictor(example.station());
        Instant from = example.seriesStart();

        List<TideExtreme> turns = predictor.extremes(from, from.plus(Duration.ofDays(7)));

        assertThat(turns).hasSizeGreaterThan(24);
        for (int i = 1; i < turns.size(); i++) {
            assertThat(turns.get(i).kind()).as("high and low must alternate")
                    .isNotEqualTo(turns.get(i - 1).kind());
            long minutes = Duration.between(turns.get(i - 1).at(), turns.get(i).at()).toMinutes();
            assertThat(minutes).as("gap between turns %d and %d", i - 1, i).isBetween(300L, 450L);
        }
    }

    @Test
    void everyHighWaterIsAboveMeanLevelAndEveryLowWaterBelowIt() {
        TideStation station = example.station();
        TidePredictor predictor = new TidePredictor(station);
        Instant from = example.seriesStart();

        for (TideExtreme turn : predictor.extremes(from, from.plus(Duration.ofDays(14)))) {
            if (turn.kind() == TideExtreme.Kind.HIGH) {
                assertThat(turn.levelMetres()).isGreaterThan(station.meanLevelMetres());
            } else {
                assertThat(turn.levelMetres()).isLessThan(station.meanLevelMetres());
            }
        }
    }

    @Test
    void noLevelCanExceedTheSumOfEveryAmplitude() {
        TideStation station = example.station();
        TidePredictor predictor = new TidePredictor(station);
        Instant from = example.seriesStart();

        // The nodal factor lifts K2 by nearly a third at the worst of the 18.61-year cycle, so the
        // bound is widened by a fifth rather than being taken as exact.
        double bound = station.largestSwingMetres() * 1.2;
        for (int hour = 0; hour < 24 * 400; hour++) {
            double level = predictor.levelMetres(from.plus(Duration.ofHours(hour)));
            assertThat(Math.abs(level - station.meanLevelMetres())).isLessThan(bound);
        }
    }

    @Test
    void aBackwardsSpanIsRefused() {
        TidePredictor predictor = new TidePredictor(example.station());
        Instant from = example.seriesStart();

        assertThatThrownBy(() -> predictor.extremes(from, from.minusSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("before");
    }

    @Test
    void aStationNeedsAtLeastOneConstituent() {
        assertThatThrownBy(() -> new TideStation(4.1, Map.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new TideStation.Harmonic(-0.1, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
