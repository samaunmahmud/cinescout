package com.cinescout.logistics.clearance;

import com.cinescout.logistics.clearance.RoadLimit.Kind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * Reading the height, width and weight values OpenStreetMap actually holds.
 *
 * <p>The cases here are the tagging guide's own examples, including the ones it lists as mistakes,
 * because the mistakes are in the data whatever the guide says.
 */
class RoadLimitTest {

    @ParameterizedTest(name = "{0} is {1} m")
    @CsvSource({
            // The forms the tagging guide asks for.
            "3,          3.00",
            "3.8,        3.80",
            "3 m,        3.00",
            "4.4 m,      4.40",
            // Feet and inches, with and without the inches.
            "6'7\",      2.0066",
            "12'6\",     3.8100",
            "14',        4.2672",
            // The forms the guide calls mistakes, which are tagged anyway. Reading them is better
            // than discarding a real limit on a technicality.
            "3.8m,       3.80",
            "0.6,        0.60",
            "'3,8',      3.80",
            "250 cm,     2.50",
            "3.8 meters, 3.80",
            "7 ft,       2.1336",
            "7 ft 2,     2.1844",
    })
    void readsTheHeightsThatAreActuallyTagged(String raw, double metres) {
        RoadLimit limit = RoadLimit.length(raw);
        assertThat(limit.kind()).isEqualTo(Kind.MEASURED);
        assertThat(limit.value()).isCloseTo(metres, within(0.001));
        assertThat(limit.raw()).isEqualTo(raw);
    }

    @ParameterizedTest
    @ValueSource(strings = {"default", "none", "no_sign", "unsigned", "DEFAULT"})
    void treatsTheNoSignWordsAsTheNationalLimitRatherThanAsNoLimit(String raw) {
        assertThat(RoadLimit.length(raw).kind()).isEqualTo(Kind.NATIONAL);
    }

    @Test
    void keepsBelowDefaultApartBecauseItIsAWarningWithNoNumberInIt() {
        RoadLimit limit = RoadLimit.length("below_default");
        assertThat(limit.kind()).isEqualTo(Kind.LOWER_UNKNOWN);
        assertThat(limit.measured()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  ", "low", "about 4m", "2.3; 7'9\"", "no_indications", "-2", "0"})
    void reportsWhatItCannotReadInsteadOfDroppingIt(String raw) {
        RoadLimit limit = RoadLimit.length(raw);
        assertThat(limit.kind()).isEqualTo(Kind.UNREADABLE);
        assertThat(limit.measured()).isFalse();
    }

    @Test
    void anUnreadableValueKeepsTheTextSoSomebodyCanGoAndLookAtIt() {
        assertThat(RoadLimit.length("about 4m-ish").raw()).isEqualTo("about 4m-ish");
    }

    @ParameterizedTest(name = "{0} is {1} t")
    @CsvSource({
            "7.5,        7.5",
            "7.5 t,      7.5",
            "18t,        18.0",
            "'3,5',      3.5",
            "7500 kg,    7.5",
            "16000 lbs,  7.2575",
            "8 st,       7.2575",
    })
    void readsWeightsInTheDocumentedUnits(String raw, double tonnes) {
        RoadLimit limit = RoadLimit.weight(raw);
        assertThat(limit.kind()).isEqualTo(Kind.MEASURED);
        assertThat(limit.value()).isCloseTo(tonnes, within(0.001));
    }

    @ParameterizedTest
    @ValueSource(strings = {"7 ton", "7 tons"})
    void refusesABareTonBecauseShortAndLongTonsDifferByATenth(String raw) {
        // Guessing would have to guess upwards or downwards; upwards lets a heavier truck onto a
        // weaker bridge, so neither is acceptable and it goes back as unreadable.
        assertThat(RoadLimit.weight(raw).kind()).isEqualTo(Kind.UNREADABLE);
    }
}
