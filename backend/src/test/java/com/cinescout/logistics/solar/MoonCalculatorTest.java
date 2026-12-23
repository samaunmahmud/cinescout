package com.cinescout.logistics.solar;

import com.cinescout.logistics.GeoPoint;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Reference times and phases were cross-checked against the PyEphem library (which uses the full VSOP87 and
 * ELP series) for the same places, dates and horizon; the calculator must be within two minutes of them.
 */
class MoonCalculatorTest {

    private static final GeoPoint LONDON = new GeoPoint(51.5074, -0.1278);
    private static final ZoneId LONDON_ZONE = ZoneId.of("Europe/London");
    private static final GeoPoint BROOKLYN = new GeoPoint(40.6782, -73.9442);
    private static final ZoneId NEW_YORK_ZONE = ZoneId.of("America/New_York");

    private static MoonDay londonOn(String date) {
        return MoonCalculator.day(LocalDate.parse(date), LONDON, LONDON_ZONE, null);
    }

    private static void assertNear(OffsetDateTime actual, String expected) {
        assertThat(actual).isNotNull();
        long minutesApart = Math.abs(Duration.between(actual.toLocalTime(), LocalTime.parse(expected)).toMinutes());
        assertThat(minutesApart).as("%s, expected about %s", actual.toLocalTime(), expected).isLessThanOrEqualTo(2);
    }

    @ParameterizedTest(name = "London, {0}: rises {1}, sets {2}, {3}% lit")
    @CsvSource({
            "2026-01-03, 15:47, 08:43, 99, Full moon",
            "2026-03-21, 06:31, 22:05, 11, Waxing crescent",
            "2026-09-07, 00:59, 18:10, 13, Waning crescent",
            "2026-12-24, 16:07, 08:57, 99, Full moon",
            "2027-02-11, 08:35, 23:03, 26, Waxing crescent",
    })
    void moonriseMoonsetAndPhaseInLondon(String date, String rise, String set, int lit, String phase) {
        MoonDay moon = londonOn(date);

        assertNear(moon.moonrise(), rise);
        assertNear(moon.moonset(), set);
        assertThat(moon.illuminationPercent()).isCloseTo(lit, org.assertj.core.data.Offset.offset(1));
        assertThat(moon.phase()).isEqualTo(phase);
    }

    @ParameterizedTest(name = "Brooklyn, {0}: rises {1}, sets {2}")
    @CsvSource({
            "2026-01-03, 16:55, 07:51",
            "2026-06-15, 05:25, 21:40",
            "2026-12-24, 17:14, 08:07",
    })
    void moonriseAndMoonsetInBrooklyn(String date, String rise, String set) {
        MoonDay moon = MoonCalculator.day(LocalDate.parse(date), BROOKLYN, NEW_YORK_ZONE, null);

        assertNear(moon.moonrise(), rise);
        assertNear(moon.moonset(), set);
    }

    @Test
    void aFullMoonIsUpAllNightAndACrescentIsNot() {
        // 24 December 2026 is a full moon: it rises in the afternoon and is still up at dawn.
        MoonDay full = londonOn("2026-12-24");
        assertThat(full.moonlitDarkness()).isNotEmpty();
        TimeWindow longest = full.moonlitDarkness().stream()
                .max((a, b) -> Long.compare(Duration.between(a.start(), a.end()).toMinutes(),
                        Duration.between(b.start(), b.end()).toMinutes()))
                .orElseThrow();
        assertThat(Duration.between(longest.start(), longest.end()).toHours()).isGreaterThanOrEqualTo(13);
        assertThat(full.summary()).startsWith("Full moon, 99% lit: moonlight after dark");

        // A thin crescent in March sets soon after the sun, so most of the night is dark.
        MoonDay crescent = londonOn("2026-03-21");
        long moonlitMinutes = crescent.moonlitDarkness().stream()
                .mapToLong(w -> Duration.between(w.start(), w.end()).toMinutes()).sum();
        assertThat(moonlitMinutes).isLessThan(120);
    }

    @Test
    void saysWhenThereIsNoMoonlightAfterDarkAtAll() {
        // A new moon is up with the sun, so it gives no light to a night exterior.
        MoonDay newMoon = londonOn("2026-06-15");

        assertThat(newMoon.illuminationPercent()).isLessThanOrEqualTo(2);
        assertThat(newMoon.phase()).isEqualTo("New moon");
        assertThat(newMoon.moonlitDarkness()).isEmpty();
        assertThat(newMoon.summary()).isEqualTo("New moon, 1% lit: no moonlight after dark, the moon is down whenever the sky is.");
    }

    @Test
    void namesEveryPhaseAsTheMonthGoesRound() {
        // Through one lunation from the new moon of 18 November 2026.
        String[] seen = new String[8];
        for (int i = 0; i <= 29; i++) {
            MoonDay day = londonOn(LocalDate.of(2026, 11, 18).plusDays(i).toString());
            for (int p = 0; p < 8; p++) {
                if (seen[p] == null && day.phase().equals(PHASES[p])) seen[p] = day.date().toString();
            }
        }
        assertThat(seen).as("every phase name should appear in one month: %s", (Object) seen).doesNotContainNull();
    }

    private static final String[] PHASES = {"New moon", "Waxing crescent", "First quarter", "Waxing gibbous",
            "Full moon", "Waning gibbous", "Last quarter", "Waning crescent"};

    @Test
    void theMoonsPositionIsGivenForEachMomentOfTheSunsPath() {
        LocalDate date = LocalDate.of(2026, 12, 24);
        SolarDay sun = SolarCalculator.day(date, LONDON, LONDON_ZONE, SceneLight.NIGHT, LocalTime.of(18, 0), LocalTime.of(2, 0));

        MoonDay moon = MoonCalculator.day(date, LONDON, LONDON_ZONE, sun);

        assertThat(moon.moonPath()).hasSameSizeAs(sun.sunPath());
        assertThat(moon.moonPath()).extracting(MoonPosition::at)
                .containsExactlyElementsOf(sun.sunPath().stream().map(SunPosition::at).toList());
        // Just after midnight a full moon is high in the south.
        MoonPosition midnight = moon.moonPath().getLast();
        assertThat(midnight.altitude()).isGreaterThan(50);
        assertThat(midnight.compass()).isEqualTo("S");
        assertThat(midnight.text()).matches("Moon from S \\(\\d+°\\), \\d+° high at 02:00");
    }

    @Test
    void anEmptySunPathLeavesTheMoonPathEmpty() {
        assertThat(londonOn("2026-12-24").moonPath()).isEmpty();
        SolarDay noTimes = SolarCalculator.day(LocalDate.of(2026, 12, 24), LONDON, LONDON_ZONE, null);
        assertThat(MoonCalculator.day(LocalDate.of(2026, 12, 24), LONDON, LONDON_ZONE, noTimes).moonPath()).isEmpty();
    }

    @Test
    void aDayOnWhichTheMoonDoesNotRiseHasNoRiseTime() {
        // The moon rises about 50 minutes later each day, so about once a month a day has no moonrise.
        LocalDate date = null;
        for (int i = 0; i < 31 && date == null; i++) {
            LocalDate candidate = LocalDate.of(2026, 10, 1).plusDays(i);
            if (MoonCalculator.day(candidate, LONDON, LONDON_ZONE, null).moonrise() == null) date = candidate;
        }

        assertThat(date).as("a day without a moonrise in October 2026").isNotNull();
        MoonDay moon = MoonCalculator.day(date, LONDON, LONDON_ZONE, null);
        assertThat(moon.moonrise()).isNull();
        assertThat(moon.moonset()).isNotNull();
        assertThat(MoonCalculator.day(date.plusDays(1), LONDON, LONDON_ZONE, null).moonrise()).isNotNull();
    }

    @Test
    void thePositionIsTheSameWhicheverWayTheMomentIsWritten() {
        OffsetDateTime inLondon = OffsetDateTime.parse("2026-12-24T01:00:00Z");
        MoonPosition here = MoonCalculator.position(inLondon, LONDON);
        MoonPosition there = MoonCalculator.position(inLondon.withOffsetSameInstant(java.time.ZoneOffset.ofHours(5)), LONDON);

        assertThat(there.azimuth()).isCloseTo(here.azimuth(), org.assertj.core.data.Offset.offset(0.001));
        assertThat(there.altitude()).isCloseTo(here.altitude(), org.assertj.core.data.Offset.offset(0.001));
    }

    @Test
    void belowTheHorizonTheTextSaysSo() {
        MoonPosition below = MoonCalculator.position(OffsetDateTime.parse("2026-06-15T22:00:00Z"), LONDON);

        assertThat(below.altitude()).isLessThan(0);
        assertThat(below.text()).matches("Moon \\d+° below the horizon \\(NW, \\d+°\\) at 22:00");
    }
}
