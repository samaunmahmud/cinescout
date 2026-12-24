package com.cinescout.logistics.schedulerisk;

import com.cinescout.logistics.schedulerisk.Setting.Kind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/** Reading whether a scene shoots outside, from the free text a script analysis produced. */
class SettingTest {

    @ParameterizedTest(name = "{0} is {1}")
    @CsvSource({
            "'EXT. BRIGHTON PIER - DAY',   EXTERIOR",
            "'rooftop',                    EXTERIOR",
            "'coastal path',               EXTERIOR",
            "'Municipal car park',         EXTERIOR",
            "'INT. KITCHEN - NIGHT',       INTERIOR",
            "'Sound stage',                INTERIOR",
            "'office',                     INTERIOR",
    })
    void theOrdinaryCasesAreRead(String setting, Kind kind) {
        assertThat(Setting.of(setting)).isEqualTo(kind);
    }

    @Test
    void aSlugLineThatNamesABeachAndShootsInARoomIsRoomsFirst() {
        // "INT. BEACH HOUSE" names a beach. Checking inside first is not arbitrary: that mistake
        // runs one way far more often than the other.
        assertThat(Setting.of("INT. BEACH HOUSE - DAY")).isEqualTo(Kind.INTERIOR);
        assertThat(Setting.of("INT. HARBOUR MASTER'S OFFICE")).isEqualTo(Kind.INTERIOR);
    }

    @Test
    void aSceneMarkedBothWaysCountsAsOutsideBecausePartOfItIs() {
        assertThat(Setting.of("INT./EXT. CAR - CONTINUOUS")).isEqualTo(Kind.EXTERIOR);
        assertThat(Setting.of("EXT/INT WAREHOUSE DOORS")).isEqualTo(Kind.EXTERIOR);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "Victorian terrace", "somewhere moody"})
    void aSettingNobodyCanReadIsAdmittedRatherThanGuessed(String setting) {
        assertThat(Setting.of(setting)).isEqualTo(Kind.UNKNOWN);
        assertThat(Setting.assumed(setting)).isTrue();
    }

    @Test
    void anUnreadableSettingCountsTowardsTheRiskButIsFlaggedAsAnAssumption() {
        // Over-counting costs a producer contingency days they may not need. Under-counting costs
        // them the coverage they drop at the end of a wet week. But the assumption is named,
        // because a figure quietly inflated by guesses is not one to budget against either.
        assertThat(Setting.weatherCanStopIt("Victorian terrace")).isTrue();
        assertThat(Setting.assumed("Victorian terrace")).isTrue();

        assertThat(Setting.weatherCanStopIt("EXT. PIER")).isTrue();
        assertThat(Setting.assumed("EXT. PIER")).isFalse();
    }

    @Test
    void anInteriorIsNeverCountedAgainstTheWeather() {
        assertThat(Setting.weatherCanStopIt("INT. KITCHEN")).isFalse();
        assertThat(Setting.assumed("INT. KITCHEN")).isFalse();
    }

    @Test
    void caseAndSurroundingPunctuationDoNotChangeTheReading() {
        assertThat(Setting.of("ext. pier")).isEqualTo(Kind.EXTERIOR);
        assertThat(Setting.of("  EXTERIOR  ")).isEqualTo(Kind.EXTERIOR);
    }
}
