package com.cinescout.logistics.power;

import com.cinescout.logistics.power.PowerPlan.Verdict;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The sizing arithmetic is checked against the worked examples published by three separate sources, the same
 * way the solar maths is checked against published NOAA times. None of the expected numbers below was worked
 * out by this project.
 */
class PowerCalculatorTest {

    private static PowerLoad continuous(int watts, int quantity) {
        return new PowerLoad("lamp", watts, quantity, true);
    }

    @Nested
    class AgainstPublishedWorkedExamples {

        /**
         * IAEI Magazine, "100% vs 80%: Choosing the right OCPD solution" (19 July 2016): a 100 A continuous load
         * needs a 125 A device, and a 300 A continuous load needs 375 A.
         */
        @ParameterizedTest(name = "{0} A continuous needs {1} A")
        @CsvSource({"100, 125", "300, 375"})
        void iaei(int continuousAmps, int expectedAmps) {
            PowerPlan plan = PowerCalculator.plan(
                    List.of(continuous(continuousAmps * 120, 1)), new PowerSupply(120, 600, 1));

            assertThat(plan.requiredAmps()).isEqualTo(expectedAmps);
        }

        /** Loomi, "Continuous Load & the 125% Rule" (updated 27 June 2026): 40 A continuous + 32 A not = 82 A. */
        @Test
        void loomi() {
            PowerPlan plan = PowerCalculator.plan(
                    List.of(new PowerLoad("continuous", 40 * 120, 1, true),
                            new PowerLoad("the rest", 32 * 120, 1, false)),
                    new PowerSupply(120, 90, 1));

            assertThat(plan.requiredAmps()).isEqualTo(82);
        }

        /** JCR Productions on NEC 210.20(A): 32 A continuous + 8 A not = 48 A. */
        @Test
        void jcr() {
            PowerPlan plan = PowerCalculator.plan(
                    List.of(new PowerLoad("continuous", 32 * 120, 1, true),
                            new PowerLoad("the rest", 8 * 120, 1, false)),
                    new PowerSupply(120, 50, 1));

            assertThat(plan.requiredAmps()).isEqualTo(48);
        }

        /** 1 / 1.25 = 0.8, so a continuous load at exactly 80% of the breakers fits, and a watt more does not. */
        @ParameterizedTest(name = "{0} A at {1} V")
        @CsvSource({"15, 120", "20, 120", "32, 120", "63, 120", "100, 120",
                "13, 230", "16, 230", "32, 230", "63, 230", "100, 230"})
        void eightyPercentIsTheSameRuleStatedBackwards(int amps, int volts) {
            int usableWatts = (int) (amps * volts * 0.8);
            PowerSupply supply = new PowerSupply(volts, amps, 1);

            assertThat(PowerCalculator.plan(List.of(continuous(usableWatts, 1)), supply).shortfallWatts())
                    .isZero();
            assertThat(PowerCalculator.plan(List.of(continuous(usableWatts + 1, 1)), supply).verdict())
                    .isEqualTo(Verdict.NEEDS_MORE_POWER);
        }
    }

    @Nested
    class TheVerdict {

        private static final PowerSupply SMALL_UK_BOARD = new PowerSupply(230, 32, 4);

        @Test
        void fitsWhenThereIsRoomToSpare() {
            PowerPlan plan = PowerCalculator.plan(List.of(continuous(2000, 3)), SMALL_UK_BOARD);

            assertThat(plan.verdict()).isEqualTo(Verdict.FITS);
            assertThat(plan.connectedWatts()).isEqualTo(6000);
            assertThat(plan.continuousWatts()).isEqualTo(6000);
            assertThat(plan.requiredAmps()).isEqualTo(33);
            assertThat(plan.availableAmps()).isEqualTo(128);
            assertThat(plan.circuitsNeeded()).isEqualTo(2);
            assertThat(plan.shortfallWatts()).isZero();
            assertThat(plan.unplaceable()).isEmpty();
        }

        @Test
        void isTightWhenTheBoardIsNearlyFull() {
            // Four 16 A circuits carry 2,944 W each at 80%, which four 736 W lamps fill exactly. Sixteen of
            // them is 11.8 kW, and 1.25 x 11.8 kW / 230 V = 64 A: the whole board, with nothing left.
            PowerPlan plan = PowerCalculator.plan(
                    List.of(continuous(736, 16)), new PowerSupply(230, 16, 4));

            assertThat(plan.verdict()).isEqualTo(Verdict.TIGHT);
            assertThat(plan.requiredAmps()).isEqualTo(64);
            assertThat(plan.availableAmps()).isEqualTo(64);
            assertThat(plan.circuitsNeeded()).isEqualTo(4);
            assertThat(plan.shortfallWatts()).isZero();
            assertThat(plan.explanation()).anyMatch(line -> line.contains("only just"));
        }

        @Test
        void needsMorePowerWhenTheLoadIsTooBig() {
            PowerPlan plan = PowerCalculator.plan(List.of(continuous(5000, 10)), SMALL_UK_BOARD);

            assertThat(plan.verdict()).isEqualTo(Verdict.NEEDS_MORE_POWER);
            assertThat(plan.connectedWatts()).isEqualTo(50_000);
            assertThat(plan.shortfallWatts()).isEqualTo(26_448); // 50 kW less the 23.55 kW the board carries
            assertThat(plan.explanation()).anyMatch(line -> line.contains("short by 26.4 kW"));
        }

        @Test
        void saysSoWhenNoCircuitsWereRecorded() {
            PowerPlan plan = PowerCalculator.plan(List.of(continuous(2000, 2)), new PowerSupply(230, 32, 0));

            assertThat(plan.verdict()).isEqualTo(Verdict.NO_SUPPLY_RECORDED);
            assertThat(plan.availableAmps()).isZero();
            assertThat(plan.circuitsNeeded()).isZero();
            assertThat(plan.explanation()).anyMatch(line -> line.contains("Ask the owner"));
        }

        @Test
        void anEmptyLoadListNeedsNothing() {
            PowerPlan plan = PowerCalculator.plan(List.of(), SMALL_UK_BOARD);

            assertThat(plan.verdict()).isEqualTo(Verdict.FITS);
            assertThat(plan.connectedWatts()).isZero();
            assertThat(plan.requiredAmps()).isZero();
            assertThat(plan.explanation()).anyMatch(line -> line.contains("nothing to work out"));
        }
    }

    @Nested
    class PackingOntoCircuits {

        @Test
        void countsTheCircuitsTheLoadActuallyFills() {
            // A 13 A UK socket circuit carries 2,392 W continuously, so two 2 kW lamps cannot share one.
            PowerPlan plan = PowerCalculator.plan(List.of(continuous(2000, 3)), new PowerSupply(230, 13, 6));

            assertThat(plan.circuitsNeeded()).isEqualTo(3);
            assertThat(plan.verdict()).isEqualTo(Verdict.FITS);
        }

        @Test
        void packsSmallLampsTogether() {
            // 2,392 W a circuit takes four 500 W lamps (2,000 W) but not five (2,500 W).
            PowerPlan plan = PowerCalculator.plan(List.of(continuous(500, 8)), new PowerSupply(230, 13, 6));

            assertThat(plan.circuitsNeeded()).isEqualTo(2);
        }

        @Test
        void failsWhenTheLoadNeedsMoreCircuitsThanTheBoardHas() {
            // 4.5 kW is inside the 26 A on the board (25 A needed), but three 1.5 kW lamps cannot share two
            // 13 A circuits without overloading one. The circuit count is what fails, not the total.
            PowerPlan plan = PowerCalculator.plan(List.of(continuous(1500, 3)), new PowerSupply(230, 13, 2));

            assertThat(plan.verdict()).isEqualTo(Verdict.NEEDS_MORE_POWER);
            assertThat(plan.shortfallWatts()).isZero();
            assertThat(plan.requiredAmps()).isLessThanOrEqualTo(plan.availableAmps());
            assertThat(plan.circuitsNeeded()).isEqualTo(3);
            assertThat(plan.explanation()).anyMatch(line -> line.contains("without overloading one"));
        }

        @Test
        void namesAnyLampTooBigForOneCircuit() {
            PowerPlan plan = PowerCalculator.plan(
                    List.of(new PowerLoad("5k fresnel", 5000, 1, true)), new PowerSupply(230, 13, 6));

            assertThat(plan.unplaceable()).containsExactly("5k fresnel");
            assertThat(plan.verdict()).isEqualTo(Verdict.NEEDS_MORE_POWER);
            assertThat(plan.explanation()).anyMatch(line -> line.contains("needs its own supply"));
        }
    }

    @Nested
    class WhatItSaysAboutTheRule {

        @Test
        void citesTheNecAtNorthAmericanVoltage() {
            PowerPlan plan = PowerCalculator.plan(List.of(continuous(1000, 1)), new PowerSupply(120, 20, 4));

            assertThat(plan.explanation()).anyMatch(line -> line.contains("NEC 210.20(A)"));
        }

        @Test
        void doesNotClaimTheNecAppliesAtUkVoltage() {
            PowerPlan plan = PowerCalculator.plan(List.of(continuous(1000, 1)), new PowerSupply(230, 32, 4));

            assertThat(plan.explanation()).noneMatch(line -> line.contains("NEC 210.20(A)"));
            assertThat(plan.explanation()).anyMatch(line ->
                    line.contains("production margin, not as a regulation"));
        }

        @Test
        void saysWhenNothingRunsLongEnoughToCount() {
            PowerPlan plan = PowerCalculator.plan(
                    List.of(new PowerLoad("quick setup", 1000, 1, false)), new PowerSupply(230, 32, 4));

            assertThat(plan.continuousWatts()).isZero();
            assertThat(plan.requiredAmps()).isEqualTo(5); // 1000 / 230, rounded up, with no 125% uplift
            assertThat(plan.explanation()).anyMatch(line -> line.contains("none of it running three hours"));
        }

        @Test
        void neverPromisesTheSupplyIsTheProductionsAlone() {
            PowerPlan plan = PowerCalculator.plan(List.of(continuous(1000, 1)), new PowerSupply(230, 32, 4));

            assertThat(plan.explanation()).anyMatch(line -> line.contains("shared with"));
        }
    }

    @Nested
    class Validation {

        @ParameterizedTest
        @ValueSource(ints = {0, -1})
        void rejectsNonsenseWattage(int watts) {
            assertThatThrownBy(() -> new PowerLoad("lamp", watts, 1, true))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("watts");
        }

        @ParameterizedTest
        @ValueSource(ints = {0, -2})
        void rejectsNonsenseQuantity(int quantity) {
            assertThatThrownBy(() -> new PowerLoad("lamp", 1000, quantity, true))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("quantity");
        }

        @Test
        void rejectsALoadWithNoName() {
            assertThatThrownBy(() -> new PowerLoad("  ", 1000, 1, true))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("name");
        }

        @Test
        void rejectsNonsenseSupply() {
            assertThatThrownBy(() -> new PowerSupply(0, 32, 1)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new PowerSupply(230, 0, 1)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new PowerSupply(230, 32, -1)).isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        void needsBothSides() {
            assertThatThrownBy(() -> PowerCalculator.plan(null, new PowerSupply(230, 32, 1)))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> PowerCalculator.plan(List.of(), null))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        void theResultCannotBeChangedAfterwards() {
            PowerPlan plan = PowerCalculator.plan(List.of(continuous(1000, 1)), new PowerSupply(230, 32, 1));

            assertThatThrownBy(() -> plan.explanation().add("nonsense"))
                    .isInstanceOf(UnsupportedOperationException.class);
            assertThatThrownBy(() -> plan.unplaceable().add("nonsense"))
                    .isInstanceOf(UnsupportedOperationException.class);
        }
    }
}
