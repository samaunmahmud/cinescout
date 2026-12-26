package com.cinescout.logistics.carbon;

import com.cinescout.logistics.carbon.CompanyMoveCarbon.Convoy;
import com.cinescout.logistics.carbon.CompanyMoveCarbon.Move;
import com.cinescout.logistics.carbon.CompanyMoveCarbon.Vehicle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/**
 * The travel line of a carbon report.
 *
 * <p>Every factor here is pinned to the published row rather than to this code: if a figure in
 * {@link CompanyMoveCarbon} is ever nudged to make a number look better, these fail.
 */
class CompanyMoveCarbonTest {

    @ParameterizedTest(name = "{0} is {1} kg CO2e per km in the 2026 set")
    @CsvSource({
            "CAR,          0.16591",
            "CAR_PETROL,   0.16152",
            "CAR_DIESEL,   0.17265",
            "CAR_HYBRID,   0.12961",
            "CAR_ELECTRIC, 0.02951",
            "VAN,          0.25612",
    })
    void theFactorsAreTheOnesTheGovernmentPublished(Vehicle vehicle, double kgPerKm) {
        assertThat(vehicle.kgPerKm()).isEqualTo(kgPerKm);
    }

    @Test
    void theYearIsStatedSoAFigureCanBeTracedToItsSet() {
        assertThat(CompanyMoveCarbon.FACTOR_YEAR).isEqualTo(2026);
    }

    @Test
    void aMoveIsEveryVehicleInTheConvoyOverTheRoadDistance() {
        Move move = CompanyMoveCarbon.move(7.8, Convoy.of(4, 2));

        // 4 × 0.16591 × 7.8 + 2 × 0.25612 × 7.8, worked out by hand
        assertThat(move.kilograms()).isCloseTo(9.17, within(0.005));
        assertThat(move.perVehicle()).containsExactly(
                Map.entry("car", 5.18), Map.entry("van", 4.0));
        assertThat(move.summary()).isEqualTo("7.8 km with 4 cars and 2 vans: 9 kg CO2e");
    }

    @Test
    void theElectricComparisonSwapsTheCarsAndLeavesTheVansAlone() {
        Move move = CompanyMoveCarbon.move(100, Convoy.of(4, 2));

        // The 2026 set has no electric-van row, so the vans keep their own factor rather than
        // being given a number nobody published.
        assertThat(move.ifElectric()).isCloseTo(4 * 0.02951 * 100 + 2 * 0.25612 * 100, within(0.02));
        assertThat(move.savingIfElectric()).isCloseTo(4 * (0.16591 - 0.02951) * 100, within(0.02));
    }

    @Test
    void aConvoyOfElectricCarsHasNothingLeftToSave() {
        Convoy electric = new Convoy(Map.of(Vehicle.CAR_ELECTRIC, 3));

        assertThat(CompanyMoveCarbon.move(50, electric).savingIfElectric()).isZero();
    }

    @Test
    void theWholeScheduleAddsUpTheLegsThatHaveADistanceAndIgnoresTheOnesThatDoNot() {
        Move total = CompanyMoveCarbon.total(Arrays.asList(7.8, 21.4, null, 103.2), Convoy.of(4, 2));

        assertThat(total.kilometres()).isEqualTo(132.4);
        assertThat(total.summary()).contains("132.4 km").contains("156 kg CO2e");
    }

    @Test
    void aScheduleWithNoDistancesAtAllIsNought() {
        assertThat(CompanyMoveCarbon.total(List.of(), Convoy.of(1, 0)).kilograms()).isZero();
    }

    @Test
    void theConvoyIsAlwaysSaidOutLoudBecauseItIsTheOnlyGuessInTheSum() {
        assertThat(Convoy.of(4, 2).describe()).isEqualTo("4 cars and 2 vans");
        assertThat(Convoy.of(1, 1).describe()).isEqualTo("1 car and 1 van");
        assertThat(Convoy.of(3, 0).describe()).as("a kind nobody is bringing is left out").isEqualTo("3 cars");
        assertThat(CompanyMoveCarbon.move(10, Convoy.of(2, 1)).summary()).contains("2 cars and 1 van");
    }

    @Test
    void weightIsWrittenForAProducerRatherThanAnAccountant() {
        assertThat(CompanyMoveCarbon.weight(0.4)).isEqualTo("under 1 kg");
        assertThat(CompanyMoveCarbon.weight(9.17)).isEqualTo("9 kg");
        assertThat(CompanyMoveCarbon.weight(1234.5)).isEqualTo("1.23 tonnes");
    }

    @Test
    void anEmptyConvoyOrAnImpossibleDistanceIsRefusedRatherThanCountedAsNought() {
        assertThatThrownBy(() -> new Convoy(Map.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Convoy.of(0, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CompanyMoveCarbon.move(-5, Convoy.of(1, 0)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CompanyMoveCarbon.move(Double.NaN, Convoy.of(1, 0)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theDefaultConvoyIsASmallUnitAndSaysSo() {
        assertThat(CompanyMoveCarbon.DEFAULT.size()).isEqualTo(6);
        assertThat(CompanyMoveCarbon.DEFAULT.describe()).isEqualTo("4 cars and 2 vans");
    }
}
