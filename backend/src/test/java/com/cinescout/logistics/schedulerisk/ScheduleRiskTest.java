package com.cinescout.logistics.schedulerisk;

import com.cinescout.logistics.schedulerisk.ScheduleRisk.Assessment;
import com.cinescout.logistics.schedulerisk.ScheduleRisk.Day;
import com.cinescout.logistics.schedulerisk.ScheduleRisk.Frequency;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.offset;

/**
 * Whether a shoot schedule survives its own weather.
 *
 * <p>The distribution is exact rather than simulated, so it can be compared against an
 * independent implementation outright. The figures below were produced by a separate Python
 * convolution and by statsmodels for the intervals, and they agree to twelve decimal places.
 */
class ScheduleRiskTest {

    private static final LocalDate START = LocalDate.parse("2027-10-04");

    private static Day exterior(int dayOffset, double washout) {
        return new Day(START.plusDays(dayOffset), "Pier", true, washout, 20, false, "rain");
    }

    private static Day covered(int dayOffset, double washout) {
        return new Day(START.plusDays(dayOffset), "Pier", true, washout, 20, true, "rain");
    }

    private static Day interior(int dayOffset) {
        return new Day(START.plusDays(dayOffset), "Studio", false, 0, 20, false, null);
    }

    // ---------------------------------------------------------------- the distribution

    @Test
    void theDistributionIsExactAndAgreesWithAnIndependentConvolution() {
        double[] distribution = ScheduleRisk.poissonBinomial(new double[]{0.3, 0.5, 0.2});

        assertThat(distribution).hasSize(4);
        assertThat(distribution[0]).isCloseTo(0.28, offset(1e-12));
        assertThat(distribution[1]).isCloseTo(0.47, offset(1e-12));
        assertThat(distribution[2]).isCloseTo(0.22, offset(1e-12));
        assertThat(distribution[3]).isCloseTo(0.03, offset(1e-12));
    }

    @Test
    void equalProbabilitiesCollapseToTheOrdinaryBinomial() {
        // Ten days at one in ten: the chance of losing none is 0.9^10, exactly.
        double[] distribution = ScheduleRisk.poissonBinomial(new double[]{
                0.1, 0.1, 0.1, 0.1, 0.1, 0.1, 0.1, 0.1, 0.1, 0.1});

        assertThat(distribution[0]).isCloseTo(Math.pow(0.9, 10), offset(1e-15));
        assertThat(distribution[1]).isCloseTo(10 * 0.1 * Math.pow(0.9, 9), offset(1e-15));
    }

    @Test
    void unequalProbabilitiesAreWhyThisIsNotJustABinomial() {
        // An eight-day autumn block, every day different. Checked against Python.
        double[] distribution = ScheduleRisk.poissonBinomial(new double[]{
                0.45, 0.62, 0.18, 0.9, 0.05, 0.33, 0.71, 0.28});

        assertThat(distribution[0]).isCloseTo(0.002277660766, offset(1e-12));
        assertThat(distribution[3]).isCloseTo(0.307008867032, offset(1e-12));
        assertThat(distribution[8]).isCloseTo(0.000148258480, offset(1e-12));
        assertThat(ScheduleRisk.tailAbove(distribution, 1)).isCloseTo(0.963439885413, offset(1e-12));
    }

    @Test
    void theDistributionAlwaysSumsToOneEvenOverALongSchedule() {
        Random random = new Random(5);
        double[] probabilities = new double[40];
        for (int i = 0; i < probabilities.length; i++) {
            probabilities[i] = 0.15 + random.nextDouble() * 0.35;
        }

        double[] distribution = ScheduleRisk.poissonBinomial(probabilities);

        double total = 0;
        double mean = 0;
        for (int k = 0; k < distribution.length; k++) {
            total += distribution[k];
            mean += k * distribution[k];
        }
        assertThat(total).isCloseTo(1.0, offset(1e-12));
        // The mean of a Poisson binomial is the sum of its probabilities, which is a check the
        // convolution cannot pass by accident.
        double expected = 0;
        for (double p : probabilities) {
            expected += p;
        }
        assertThat(mean).isCloseTo(expected, offset(1e-9));
    }

    @Test
    void certaintyAtEitherEndIsHandledWithoutSpecialCasing() {
        double[] certain = ScheduleRisk.poissonBinomial(new double[]{0.0, 0.0, 1.0});

        assertThat(certain[1]).isCloseTo(1.0, offset(1e-15));
        assertThat(certain[0]).isZero();
    }

    // ---------------------------------------------------------------- what it means

    @Test
    void aCoverSetMeansTheDayCostsNothingBecauseTheUnitStillShoots() {
        // Counting a covered day as lost would recommend contingency the production has bought.
        assertThat(covered(0, 0.9).costProbability()).isZero();
        assertThat(exterior(0, 0.9).costProbability()).isCloseTo(0.9, offset(1e-12));
    }

    @Test
    void anInteriorDayCannotBeRainedOff() {
        assertThat(interior(0).costProbability()).isZero();

        Assessment assessment = ScheduleRisk.assess(List.of(interior(0), interior(1)), 0);

        assertThat(assessment.expectedLost()).isZero();
        assertThat(assessment.summary()).contains("Nothing in this schedule shoots outside");
    }

    @Test
    void theContingencyIsJudgedAgainstTheDistributionAndNotARuleOfThumb() {
        List<Day> days = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            days.add(exterior(i, 0.4));
        }

        Assessment assessment = ScheduleRisk.assess(days, 2);

        assertThat(assessment.expectedLost()).isCloseTo(8.0, offset(1e-9));
        // Two weather days against eight expected: this is the case the rule of thumb misses.
        assertThat(assessment.overrunChance()).isGreaterThan(0.99);
        assertThat(assessment.needForEighty()).isGreaterThan(assessment.contingencyDays());
        assertThat(assessment.needForNinety()).isGreaterThanOrEqualTo(assessment.needForEighty());
        assertThat(assessment.summary()).contains("chance of needing more than that");
    }

    @Test
    void aGenerousContingencyIsToldItIsGenerousRatherThanNagged() {
        List<Day> days = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            days.add(exterior(i, 0.1));
        }

        Assessment assessment = ScheduleRisk.assess(days, 6);

        assertThat(assessment.overrunChance()).isLessThan(0.01);
        assertThat(assessment.summary()).contains("comfortably");
    }

    @ParameterizedTest(name = "{0} confidence needs {1} days")
    @CsvSource({"0.80, 2", "0.95, 3"})
    void theContingencyNeededIsTheSmallestThatReachesTheConfidence(double confidence, int expected) {
        double[] distribution = ScheduleRisk.poissonBinomial(new double[]{
                0.1, 0.1, 0.1, 0.1, 0.1, 0.1, 0.1, 0.1, 0.1, 0.1});

        assertThat(ScheduleRisk.daysFor(distribution, confidence)).isEqualTo(expected);
    }

    @Test
    void theRiskiestUncoveredDaysAreTheOnesWorthMovingACoverSetTo() {
        Assessment assessment = ScheduleRisk.assess(List.of(
                exterior(0, 0.2), covered(1, 0.95), exterior(2, 0.8), interior(3), exterior(4, 0.5)), 1);

        assertThat(ScheduleRisk.worthCovering(assessment))
                .extracting(Day::washoutProbability)
                .containsExactly(0.8, 0.5, 0.2);
    }

    @Test
    void daysWithTooLittleRecordAreListedRatherThanGuessedAt() {
        // A rate from two Octobers is not a probability, and presenting it as one is worse than
        // saying nothing: a producer would budget against it.
        Day thin = new Day(START, "New pier", true, 0.5, 2, false, "rain");

        Assessment assessment = ScheduleRisk.assess(List.of(thin, exterior(1, 0.2)), 1);

        assertThat(assessment.thinEvidence()).containsExactly(thin);
        assertThat(assessment.summary()).contains("too few years of record");
    }

    @Test
    void itSaysPlainlyThatItIsAClimatologyAndNotAForecast() {
        Assessment assessment = ScheduleRisk.assess(List.of(exterior(0, 0.3)), 0);

        assertThat(assessment.summary())
                .contains("what those weeks are usually like, not a forecast");
    }

    @Test
    void anEmptyScheduleSaysSoRatherThanDividingByAnything() {
        Assessment assessment = ScheduleRisk.assess(List.of(), 3);

        assertThat(assessment.shootDays()).isZero();
        assertThat(assessment.expectedLost()).isZero();
        assertThat(assessment.distribution()).containsExactly(1.0);
        assertThat(assessment.summary()).contains("No shoot days");
    }

    // ---------------------------------------------------------------- the frequency

    @ParameterizedTest(name = "{0} of {1} is {2} [{3}, {4}]")
    @CsvSource({
            // Checked against statsmodels proportion_confint(method='wilson').
            " 3, 20, 0.15, 0.0523687459, 0.3604188647",
            " 0, 30, 0.00, 0.0000000000, 0.1135133932",
            "18, 20, 0.90, 0.6989663548, 0.9721335188",
    })
    void theWashoutRateCarriesAWilsonIntervalBecauseEightOctobersIsNotEighty(
            int unworkable, int observed, double rate, double low, double high) {
        Frequency frequency = ScheduleRisk.frequency(unworkable, observed, 20);

        assertThat(frequency.rate()).isCloseTo(rate, offset(1e-12));
        assertThat(frequency.low()).isCloseTo(low, offset(1e-9));
        assertThat(frequency.high()).isCloseTo(high, offset(1e-9));
    }

    @Test
    void aRateOfNoughtStillHasAnUpperBoundBecauseItHasNotRainedYetIsNotNeverRains() {
        Frequency frequency = ScheduleRisk.frequency(0, 30, 10);

        assertThat(frequency.rate()).isZero();
        assertThat(frequency.high()).isGreaterThan(0.1);
    }

    @Test
    void tooFewYearsIsNotDependableWhateverTheRateLooksLike() {
        assertThat(ScheduleRisk.frequency(1, 4, 4).dependable()).isFalse();
        assertThat(ScheduleRisk.frequency(1, 4, ScheduleRisk.MIN_YEARS).dependable()).isTrue();
    }

    @Test
    void noObservationsAtAllGivesNoRateRatherThanNought() {
        Frequency frequency = ScheduleRisk.frequency(0, 0, 0);

        assertThat(frequency.rate()).isNaN();
        assertThat(frequency.dependable()).isFalse();
    }
}
