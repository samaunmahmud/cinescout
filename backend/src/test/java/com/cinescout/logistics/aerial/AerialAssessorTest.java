package com.cinescout.logistics.aerial;

import com.cinescout.logistics.LogisticsReport.Aerial;
import com.cinescout.logistics.LogisticsReport.AerialDay;
import com.cinescout.logistics.LogisticsReport.AerialHour;
import com.cinescout.logistics.LogisticsReport.FlyingWindow;
import com.cinescout.logistics.LogisticsReport.SectionStatus;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AerialAssessorTest {

    private static final LocalDate DAY = LocalDate.of(2026, 9, 23);
    /** DJI's published figures for an Inspire 3: 14 m/s in flight, 12 m/s to take off and land. */
    private static final AircraftLimits INSPIRE_3 = new AircraftLimits("DJI Inspire 3", 50.4, 43.2, 100);

    private static HourlyWind hour(int atHour, Double s10, Double s80, Double s120, Double s180, Double gust) {
        return new HourlyWind(LocalDateTime.of(DAY, LocalTime.of(atHour, 0)), s10, s80, s120, s180, gust);
    }

    /** A calm hour: 12 km/h at the surface rising to 20 at 80 m, gusting 18 at the surface. */
    private static HourlyWind calm(int atHour) {
        return hour(atHour, 12.0, 20.0, 23.0, 26.0, 18.0);
    }

    /** A hard hour: 40 km/h at the surface, gusting 60, well over the aircraft at height. */
    private static HourlyWind blowing(int atHour) {
        return hour(atHour, 40.0, 62.0, 68.0, 74.0, 60.0);
    }

    private static Aerial assess(List<HourlyWind> hours) {
        return AerialAssessor.assess(hours, INSPIRE_3, SectionStatus.OK, null);
    }

    private static AerialDay onlyDay(Aerial aerial) {
        assertThat(aerial.days()).hasSize(1);
        return aerial.days().getFirst();
    }

    @Test
    void aCalmHourIsFlyableAndReportsBothTheSurfaceWindAndTheWindAtHeight() {
        AerialHour hour = onlyDay(assess(List.of(calm(9)))).hours().getFirst();

        assertThat(hour.verdict()).isEqualTo(FlyingVerdict.FLYABLE);
        assertThat(hour.speed10mKmh()).isEqualTo(12.0);
        // 21.651... at 100 m, rounded for display; nearly twice the surface figure.
        assertThat(hour.speedAtHeightKmh()).isEqualTo(21.7);
        assertThat(hour.gustAtHeightKmh()).isEqualTo(32.5);
        assertThat(hour.reason()).contains("100 m");
    }

    @Test
    void anHourOverTheAircraftsLimitAtHeightIsGrounded() {
        AerialHour hour = onlyDay(assess(List.of(blowing(9)))).hours().getFirst();

        assertThat(hour.verdict()).isEqualTo(FlyingVerdict.GROUNDED);
        assertThat(hour.reason()).contains("in-flight limit");
    }

    @Test
    void anHourIsGroundedByTheTakeOffLimitEvenWhenTheAirAtHeightWouldBeFine() {
        // 45 km/h at the surface is over the 43.2 take-off limit, but with no shear the air at 100 m is calmer
        // than the in-flight limit. The aircraft still cannot get off the ground.
        AerialHour hour = onlyDay(assess(List.of(hour(9, 45.0, 45.0, 45.0, 45.0, 45.0)))).hours().getFirst();

        assertThat(hour.verdict()).isEqualTo(FlyingVerdict.GROUNDED);
        assertThat(hour.reason()).contains("takes off and lands");
    }

    @Test
    void anHourInsideTheLimitButWithLittleInReserveIsMarginal() {
        // Gusts reach about 46 km/h at 100 m: inside the 50.4 limit, past four fifths of it.
        AerialHour hour = onlyDay(assess(List.of(hour(9, 22.0, 36.0, 39.0, 42.0, 27.0)))).hours().getFirst();

        assertThat(hour.verdict()).isEqualTo(FlyingVerdict.MARGINAL);
        assertThat(hour.gustAtHeightKmh()).isBetween(INSPIRE_3.marginalKmh(), INSPIRE_3.inFlightKmh());
        assertThat(hour.reason()).contains("little in reserve");
    }

    @Test
    void anHourTheForecastSaysNothingAboutHasNoVerdictRatherThanAGuess() {
        AerialHour hour = onlyDay(assess(List.of(hour(9, null, null, null, null, null)))).hours().getFirst();

        assertThat(hour.verdict()).isNull();
        assertThat(hour.speedAtHeightKmh()).isNull();
        assertThat(hour.reason()).contains("no wind at any height");
    }

    @Test
    void whenNoGustCanBeDerivedTheMeanWindIsJudgedOnItsOwn() {
        AerialHour hour = onlyDay(assess(List.of(hour(9, 12.0, 20.0, 23.0, 26.0, null)))).hours().getFirst();

        assertThat(hour.gustAtHeightKmh()).isNull();
        assertThat(hour.verdict()).isEqualTo(FlyingVerdict.FLYABLE);
    }

    @Test
    void consecutiveFlyableHoursBecomeOneWindowAndItsEndIsTheLastHourInIt() {
        AerialDay day = onlyDay(assess(List.of(calm(6), calm(7), calm(8), blowing(9))));

        assertThat(day.windows()).containsExactly(
                new FlyingWindow(LocalTime.of(6, 0), LocalTime.of(8, 0), FlyingVerdict.FLYABLE));
    }

    @Test
    void aMarginalHourBreaksAFlyableWindowRatherThanJoiningIt() {
        AerialDay day = onlyDay(assess(List.of(
                calm(6), calm(7),
                hour(8, 22.0, 36.0, 39.0, 42.0, 27.0), // marginal
                calm(9))));

        assertThat(day.windows()).containsExactly(
                new FlyingWindow(LocalTime.of(6, 0), LocalTime.of(7, 0), FlyingVerdict.FLYABLE),
                new FlyingWindow(LocalTime.of(8, 0), LocalTime.of(8, 0), FlyingVerdict.MARGINAL),
                new FlyingWindow(LocalTime.of(9, 0), LocalTime.of(9, 0), FlyingVerdict.FLYABLE));
    }

    @Test
    void aDayIsJudgedByItsWorstHourButStillListsTheWindowsItHas() {
        AerialDay day = onlyDay(assess(List.of(calm(6), calm(7), blowing(13))));

        assertThat(day.verdict()).isEqualTo(FlyingVerdict.GROUNDED);
        assertThat(day.windows()).hasSize(1);
        assertThat(day.summary()).contains("1 window");
    }

    @Test
    void aDayWithNothingFlyableSaysSoPlainly() {
        AerialDay day = onlyDay(assess(List.of(blowing(6), blowing(7))));

        assertThat(day.verdict()).isEqualTo(FlyingVerdict.GROUNDED);
        assertThat(day.windows()).isEmpty();
        assertThat(day.summary()).contains("Nothing flyable");
    }

    @Test
    void hoursAreGroupedByDateAndSortedEvenWhenTheyArriveOutOfOrder() {
        List<HourlyWind> hours = new ArrayList<>(List.of(
                new HourlyWind(LocalDateTime.of(DAY.plusDays(1), LocalTime.of(7, 0)), 12.0, 20.0, 23.0, 26.0, 18.0),
                calm(9),
                calm(7)));

        Aerial aerial = assess(hours);

        assertThat(aerial.days()).extracting(AerialDay::date).containsExactly(DAY, DAY.plusDays(1));
        assertThat(aerial.days().getFirst().hours()).extracting(AerialHour::time)
                .containsExactly(LocalTime.of(7, 0), LocalTime.of(9, 0));
    }

    @Test
    void theSectionCarriesTheAircraftAndTheLimitsItWasJudgedAgainst() {
        Aerial aerial = assess(List.of(calm(9)));

        assertThat(aerial.aircraft()).isEqualTo("DJI Inspire 3");
        assertThat(aerial.inFlightLimitKmh()).isEqualTo(50.4);
        assertThat(aerial.takeoffLimitKmh()).isEqualTo(43.2);
        assertThat(aerial.heightMeters()).isEqualTo(100);
        assertThat(aerial.aboveOpenCategoryCeiling()).isFalse();
    }

    @Test
    void theCaveatsNameTheInterpolationTheGustEstimateAndTheAirspaceTheAppDoesNotKnowAbout() {
        Aerial aerial = assess(List.of(calm(9)));

        assertThat(aerial.caveats()).anyMatch(c -> c.contains("logarithm of height"));
        assertThat(aerial.caveats()).anyMatch(c -> c.contains("estimate"));
        assertThat(aerial.caveats()).anyMatch(c -> c.contains("NATS"));
        assertThat(aerial.caveats()).noneMatch(c -> c.contains("operational authorisation from the CAA"));
    }

    @Test
    void aShotAboveTheOpenCategoryCeilingIsFlaggedAsNeedingAnAuthorisation() {
        Aerial aerial = AerialAssessor.assess(List.of(calm(9)),
                new AircraftLimits("DJI Inspire 3", 50.4, 43.2, 150), SectionStatus.OK, null);

        assertThat(aerial.aboveOpenCategoryCeiling()).isTrue();
        assertThat(aerial.caveats()).anyMatch(c -> c.contains("operational authorisation from the CAA"));
    }

    @Test
    void anUnavailableSectionStillSaysWhatTheUnitFliesAndWhy() {
        Aerial aerial = AerialAssessor.unavailable("The wind forecast could not be reached; try again later.", INSPIRE_3);

        assertThat(aerial.status()).isEqualTo(SectionStatus.UNAVAILABLE);
        assertThat(aerial.message()).contains("could not be reached");
        assertThat(aerial.days()).isEmpty();
        assertThat(aerial.aircraft()).isEqualTo("DJI Inspire 3");
        assertThat(aerial.caveats()).isNotEmpty();
    }

    @Test
    void aHalfDescribedOrImpossibleAerialUnitIsRefused() {
        assertThat(java.util.stream.Stream.of(
                        (Runnable) () -> new AircraftLimits("x", 0, 40, 100),
                        () -> new AircraftLimits("x", 50, 0, 100),
                        () -> new AircraftLimits("x", 50, 40, 0),
                        () -> new AircraftLimits("x", 50, 40, 181))
                .allMatch(AerialAssessorTest::refused)).isTrue();
    }

    private static boolean refused(Runnable construction) {
        try {
            construction.run();
            return false;
        } catch (IllegalArgumentException expected) {
            return true;
        }
    }

    @Test
    void aBlankAircraftNameIsStoredAsNoNameAtAll() {
        assertThat(new AircraftLimits("   ", 50.4, 43.2, 100).aircraft()).isNull();
    }
}
