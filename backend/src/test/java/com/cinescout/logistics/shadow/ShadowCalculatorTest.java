package com.cinescout.logistics.shadow;

import com.cinescout.logistics.shadow.ShadowCalculator.Blocker;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.Optional;

import static com.cinescout.logistics.shadow.Buildings.SPOT;
import static com.cinescout.logistics.shadow.Buildings.square;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * The spot is shaded when a building's top is higher than the line of sight to the sun where it crosses it.
 * Every case here can be worked out by hand: a wall d metres away and h metres high blocks the sun below
 * atan(h / d).
 */
class ShadowCalculatorTest {

    /** 20 m tall, its near wall 10 m due south of the spot: it blocks the sun below atan(20/10) = 63.4°. */
    private static final List<Building> SOUTH = List.of(square("Hanover House", 0, -20, 20, 20));

    @ParameterizedTest(name = "sun at {0}° from the south: {1}")
    @CsvSource({"5, true", "45, true", "63, true", "64, false", "80, false"})
    void aBuildingBlocksTheSunUntilItRisesAboveTheTopOfIt(double elevation, boolean shaded) {
        assertThat(ShadowCalculator.blocker(SPOT, SOUTH, 180, elevation).isPresent()).isEqualTo(shaded);
    }

    @Test
    void saysWhichBuildingAndHowFarAway() {
        Optional<Blocker> blocker = ShadowCalculator.blocker(SPOT, SOUTH, 180, 30);

        assertThat(blocker).isPresent();
        assertThat(blocker.get().building().name()).isEqualTo("Hanover House");
        assertThat(blocker.get().distanceMeters()).isCloseTo(10, within(0.1));
        assertThat(blocker.get().neededHeightMeters()).isCloseTo(10 * Math.tan(Math.toRadians(30)), within(0.01));
    }

    @Test
    void aBuildingOnTheOtherSideNeverShadesTheSpot() {
        assertThat(ShadowCalculator.blocker(SPOT, SOUTH, 0, 10)).isEmpty();
        assertThat(ShadowCalculator.blocker(SPOT, SOUTH, 90, 10)).isEmpty();
    }

    @Test
    void theNearestOfSeveralIsTheOneReported() {
        Building near = square("near", 0, -20, 20, 40);
        Building far = square("far", 0, -60, 20, 90);

        Optional<Blocker> blocker = ShadowCalculator.blocker(SPOT, List.of(far, near), 180, 20);

        assertThat(blocker).isPresent();
        assertThat(blocker.get().building().name()).isEqualTo("near");
    }

    @Test
    void aStructureThatStartsAboveTheGroundOnlyShadesWhatPassesUnderItsTop() {
        // A bridge 10 m up and 3 m thick, its near edge 5 m away: it shades the sun between atan(10/5) = 63.4°
        // and atan(13/5) = 69°, and nothing else.
        Building bridge = new Building("the bridge", square("x", 0, -10, 10, 13).outline(), 13, 10, false);

        assertThat(ShadowCalculator.blocker(SPOT, List.of(bridge), 180, 40)).as("the sun passes under it").isEmpty();
        assertThat(ShadowCalculator.blocker(SPOT, List.of(bridge), 180, 65)).as("blocked by the deck").isPresent();
        assertThat(ShadowCalculator.blocker(SPOT, List.of(bridge), 180, 70)).as("the sun is above it").isEmpty();
    }

    @Test
    void nothingIsShadedWhenTheSunIsOnOrBelowTheHorizonOrThereAreNoBuildings() {
        assertThat(ShadowCalculator.blocker(SPOT, SOUTH, 180, 0)).isEmpty();
        assertThat(ShadowCalculator.blocker(SPOT, SOUTH, 180, -10)).isEmpty();
        assertThat(ShadowCalculator.blocker(SPOT, List.of(), 180, 30)).isEmpty();
    }

    @Test
    void anOutlineWithTooFewCornersIsIgnoredRatherThanGuessedAt() {
        Building line = new Building("a wall", List.of(Buildings.at(0, -10)), 50, 0, false);

        assertThat(ShadowCalculator.blocker(SPOT, List.of(line), 180, 10)).isEmpty();
    }
}
