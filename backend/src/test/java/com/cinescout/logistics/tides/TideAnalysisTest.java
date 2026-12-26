package com.cinescout.logistics.tides;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Harmonic analysis: can a record of past water levels be turned back into the constants it was
 * built from, and does the code refuse to pretend when the record is too short?
 *
 * <p>Every record here is generated from the worked example's constants, so the answer is known
 * before the fit runs.
 */
class TideAnalysisTest {

    private static final List<Constituent> ALL = List.of(Constituent.values());

    private final WorkedExample example = WorkedExample.load();

    private List<TideAnalysis.Reading> record(int days, double noiseMetres, long seed) {
        TidePredictor truth = new TidePredictor(example.station());
        Random random = new Random(seed);
        Instant start = Instant.parse("2026-03-01T00:00:00Z");
        List<TideAnalysis.Reading> readings = new ArrayList<>();
        for (int i = 0; i < days * 24 * 4; i++) {
            Instant at = start.plusSeconds(i * 900L);
            double level = truth.levelMetres(at);
            if (noiseMetres > 0) {
                level += random.nextGaussian() * noiseMetres;
            }
            readings.add(new TideAnalysis.Reading(at, level));
        }
        return readings;
    }

    @Test
    void aLongCleanRecordReturnsTheConstantsItWasBuiltFrom() {
        TideStation fitted = TideAnalysis.fit(record(200, 0, 1), ALL);

        assertThat(fitted.meanLevelMetres())
                .isCloseTo(example.station().meanLevelMetres(), org.assertj.core.data.Offset.offset(1e-9));
        for (Constituent c : ALL) {
            TideStation.Harmonic want = example.station().harmonics().get(c);
            TideStation.Harmonic got = fitted.harmonics().get(c);
            assertThat(got.amplitudeMetres()).as("%s amplitude", c)
                    .isCloseTo(want.amplitudeMetres(), org.assertj.core.data.Offset.offset(1e-9));
            assertThat(got.phaseDegrees()).as("%s phase", c)
                    .isCloseTo(want.phaseDegrees(), org.assertj.core.data.Offset.offset(1e-6));
        }
    }

    /**
     * Two constituents can only be told apart once the record is long enough for them to drift a
     * whole cycle out of step. S2 and K2 are 0.082 degrees an hour apart, which takes 182.6 days,
     * and so are K1 and P1. A month of data cannot carry either pair, and the fit says so instead
     * of returning a confident-looking answer that has split one signal in two.
     */
    @Test
    void aShortRecordIsRefusedForConstituentsItCannotSeparate() {
        assertThat(TideAnalysis.daysNeededFor(ALL)).isCloseTo(182.6, org.assertj.core.data.Offset.offset(0.1));

        assertThatThrownBy(() -> TideAnalysis.fit(record(29, 0, 1), ALL))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("K2")
                .hasMessageContaining("P1");
    }

    @Test
    void separableGrowsWithTheLengthOfTheRecord() {
        assertThat(TideAnalysis.separable(Duration.ofDays(15), ALL))
                .containsExactly(Constituent.M2, Constituent.S2, Constituent.K1,
                        Constituent.O1, Constituent.M4, Constituent.MS4);
        assertThat(TideAnalysis.separable(Duration.ofDays(29), ALL))
                .containsExactly(Constituent.M2, Constituent.S2, Constituent.N2, Constituent.K1,
                        Constituent.O1, Constituent.Q1, Constituent.M4, Constituent.MS4);
        assertThat(TideAnalysis.separable(Duration.ofDays(183), ALL))
                .containsExactlyElementsOf(ALL);
    }

    /**
     * Tying K2 to S2 and P1 to K1 at the ratios the equilibrium tide gives them is the standard way
     * to handle a short record. Measured here: fitting a month and predicting the fortnight after
     * it goes from about 15 cm of error to about 1 cm.
     *
     * <p>This fixture's K2 is 0.280 of its S2, close to the 0.272 the inference assumes, so the
     * improvement flatters itself; {@link #inferenceStillHelpsWhenItsAssumptionIsWrong} puts a
     * figure on what happens when a coast disagrees.
     */
    @Test
    void inferenceTurnsAMonthOfDataIntoAUsablePrediction() {
        List<TideAnalysis.Reading> month = record(29, 0, 1);
        List<Constituent> separable = TideAnalysis.separable(Duration.ofDays(29), ALL);

        double withoutInference = forecastErrorCentimetres(
                TideAnalysis.fit(month, separable), 29);
        double withInference = forecastErrorCentimetres(
                TideAnalysis.fit(month, separable, TideAnalysis.EQUILIBRIUM_INFERENCES), 29);

        assertThat(withoutInference).as("no inference").isBetween(10.0, 25.0);
        assertThat(withInference).as("with inference").isLessThan(2.0);
        assertThat(withInference).isLessThan(withoutInference / 5);
    }

    /**
     * Inference is an assumption, not a free win, and this pins where it stops paying.
     *
     * <p>Measured on this fixture, fitting a month and predicting the fortnight after it: while the
     * real K2 lags S2 by less than about 40 degrees, assuming no lag at all still beats leaving K2
     * out. Once the real lag reaches 90 degrees the assumption is worth less than nothing, and on a
     * coast whose K2 is small the crossover comes earlier still.
     *
     * <p>So the equilibrium ratios are offered rather than applied by default, and a caller who
     * knows the local constants should pass their own.
     */
    @Test
    void inferenceHelpsWhileItsPhaseAssumptionIsCloseAndHurtsOnceItIsNot() {
        double closeGain = inferenceGainCentimetres(0.272, 20);
        assertThat(closeGain).as("K2 lagging S2 by 20 degrees: inference should win clearly")
                .isGreaterThan(5.0);

        double stretched = inferenceGainCentimetres(0.272, 40);
        assertThat(stretched).as("40 degrees out: inference should still win").isGreaterThan(0);

        double tooFar = inferenceGainCentimetres(0.150, 90);
        assertThat(tooFar).as("a small K2 90 degrees out: inference should now cost accuracy")
                .isLessThan(0);
    }

    /**
     * How many centimetres of forecast error inference saves on a coast whose K2 is
     * {@code ratio} of its S2 and lags it by {@code lagDegrees}. Negative means it made things
     * worse.
     */
    private double inferenceGainCentimetres(double ratio, double lagDegrees) {
        java.util.Map<Constituent, TideStation.Harmonic> coast =
                new java.util.EnumMap<>(example.station().harmonics());
        TideStation.Harmonic s2 = coast.get(Constituent.S2);
        coast.put(Constituent.K2, new TideStation.Harmonic(
                s2.amplitudeMetres() * ratio, (s2.phaseDegrees() + lagDegrees) % 360));
        // P1 is left at the ratio the inference assumes, so only K2 is being varied.
        TideStation.Harmonic k1 = coast.get(Constituent.K1);
        coast.put(Constituent.P1,
                new TideStation.Harmonic(k1.amplitudeMetres() * 0.331, k1.phaseDegrees()));
        TidePredictor truth = new TidePredictor(
                new TideStation(example.station().meanLevelMetres(), coast));

        Instant start = Instant.parse("2026-03-01T00:00:00Z");
        List<TideAnalysis.Reading> month = new ArrayList<>();
        for (int i = 0; i < 29 * 24 * 4; i++) {
            Instant at = start.plusSeconds(i * 900L);
            month.add(new TideAnalysis.Reading(at, truth.levelMetres(at)));
        }
        List<Constituent> separable = TideAnalysis.separable(Duration.ofDays(29), ALL);

        double without = forecastErrorCentimetres(TideAnalysis.fit(month, separable), 29, truth);
        double with = forecastErrorCentimetres(
                TideAnalysis.fit(month, separable, TideAnalysis.EQUILIBRIUM_INFERENCES), 29, truth);
        return without - with;
    }

    @Test
    void noiseOnTheRecordLeavesTheFitCloseButNotExact() {
        TideStation fitted = TideAnalysis.fit(record(200, 0.05, 20261226), ALL);

        double worst = 0;
        for (Constituent c : ALL) {
            worst = Math.max(worst, Math.abs(fitted.harmonics().get(c).amplitudeMetres()
                    - example.station().harmonics().get(c).amplitudeMetres()));
        }
        assertThat(worst).as("5 cm of noise must not move any amplitude by more than 1 cm")
                .isLessThan(0.01);
        assertThat(worst).as("and it must move something, or the noise is not reaching the fit")
                .isGreaterThan(0);
    }

    @Test
    void anInferenceWithNothingToHangOnIsRefused() {
        List<TideAnalysis.Reading> month = record(29, 0, 1);

        assertThatThrownBy(() -> TideAnalysis.fit(month, List.of(Constituent.M2),
                List.of(new TideAnalysis.Inference(Constituent.K2, Constituent.S2, 0.272, 0))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not being fitted");

        assertThatThrownBy(() -> TideAnalysis.fit(month, List.of(Constituent.M2, Constituent.S2, Constituent.K2),
                List.of(new TideAnalysis.Inference(Constituent.K2, Constituent.S2, 0.272, 0))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("both fitted and inferred");
    }

    @Test
    void tooFewReadingsIsRefusedRatherThanFitted() {
        List<TideAnalysis.Reading> few = record(29, 0, 1).subList(0, 5);

        assertThatThrownBy(() -> TideAnalysis.fit(few, List.of(Constituent.M2, Constituent.S2, Constituent.N2)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("at least");
    }

    private double forecastErrorCentimetres(TideStation fitted, int daysOfRecord) {
        return forecastErrorCentimetres(fitted, daysOfRecord, new TidePredictor(example.station()));
    }

    /** Root-mean-square difference from the truth over the fortnight after the record ends. */
    private double forecastErrorCentimetres(TideStation fitted, int daysOfRecord, TidePredictor truth) {
        TidePredictor predictor = new TidePredictor(fitted);
        Instant from = Instant.parse("2026-03-01T00:00:00Z").plusSeconds(daysOfRecord * 86400L);
        double sumOfSquares = 0;
        int samples = 14 * 24 * 6;
        for (int i = 0; i < samples; i++) {
            Instant at = from.plusSeconds(i * 600L);
            double difference = predictor.levelMetres(at) - truth.levelMetres(at);
            sumOfSquares += difference * difference;
        }
        return 100 * Math.sqrt(sumOfSquares / samples);
    }
}
