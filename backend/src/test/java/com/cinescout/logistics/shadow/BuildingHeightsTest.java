package com.cinescout.logistics.shadow;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** OpenStreetMap's height conventions: metres unless it says otherwise, and feet and inches as 7'4". */
class BuildingHeightsTest {

    @ParameterizedTest(name = "height={0} is {1} m")
    @CsvSource({
            "25, 25",
            "25 m, 25",
            "25m, 25",
            "12.5, 12.5",
            "100 ft, 30.48",
            "7'4\", 2.2352",
            "7', 2.1336",
    })
    void readsAHeightInAnyUnitOpenStreetMapAllows(String tagged, double meters) {
        assertThat(BuildingHeights.length(tagged)).isCloseTo(meters, within(0.001));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"tall", "about 20", "-5", "0", "2000", "20 fathoms"})
    void refusesWhatIsNotAHeightRatherThanGuessing(String tagged) {
        assertThat(BuildingHeights.length(tagged)).isNull();
    }

    @Test
    void usesTheNumberOfFloorsOnlyWhenNoHeightIsTagged() {
        assertThat(BuildingHeights.topMeters(Map.of("height", "18", "building:levels", "4"))).isEqualTo(18);
        assertThat(BuildingHeights.estimated(Map.of("height", "18", "building:levels", "4"))).isFalse();

        assertThat(BuildingHeights.topMeters(Map.of("building:levels", "4"))).isEqualTo(12); // 3 m a floor
        assertThat(BuildingHeights.estimated(Map.of("building:levels", "4"))).isTrue();
        assertThat(BuildingHeights.topMeters(Map.of("levels", "2"))).isEqualTo(6);
    }

    @Test
    void aBuildingThatSaysNothingAboutItsHeightHasNone() {
        assertThat(BuildingHeights.topMeters(Map.of("building", "yes"))).isNull();
        assertThat(BuildingHeights.topMeters(Map.of("building:levels", "nope"))).isNull();
        assertThat(BuildingHeights.topMeters(null)).isNull();
    }

    @Test
    void readsWhereAnOverhangingStructureStarts() {
        // The wiki's example: a bridge 10 m above the ground and 3 m high.
        assertThat(BuildingHeights.bottomMeters(Map.of("min_height", "10", "height", "13"))).isEqualTo(10);
        assertThat(BuildingHeights.bottomMeters(Map.of("building:min_level", "3"))).isEqualTo(9);
        assertThat(BuildingHeights.bottomMeters(Map.of("height", "13"))).isZero();
        assertThat(BuildingHeights.bottomMeters(null)).isZero();
    }
}
