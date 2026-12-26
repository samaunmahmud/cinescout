package com.cinescout.logistics.noise;

import com.cinescout.logistics.places.PlaceKind;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.Month;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

class QuietHoursPlannerTest {

    private static final LocalDate WEDNESDAY = LocalDate.of(2026, Month.JUNE, 10);
    private static final LocalDate SATURDAY = LocalDate.of(2026, Month.JUNE, 13);
    private static final LocalDate SUNDAY = LocalDate.of(2026, Month.JUNE, 14);
    /** Christmas Day 2026 falls on a Friday, so it is a bank holiday on a weekday. */
    private static final LocalDate BANK_HOLIDAY = LocalDate.of(2026, Month.DECEMBER, 25);

    private static QuietHoursPlanner.Source source(PlaceKind kind, String name, int distance) {
        return new QuietHoursPlanner.Source(kind, name, distance);
    }

    private static NoiseDay day(LocalDate date, List<QuietHoursPlanner.Source> sources, LocalTime call, LocalTime wrap) {
        return QuietHoursPlanner.days(List.of(date), sources, call, wrap, 15).get(0);
    }

    // --- the shape of the day --------------------------------------------------------------------------

    @Test
    void readsTheDayOfTheWeek() {
        assertThat(day(WEDNESDAY, List.of(), null, null).dayShape()).isEqualTo(DayShape.WEEKDAY);
        assertThat(day(SATURDAY, List.of(), null, null).dayShape()).isEqualTo(DayShape.SATURDAY);
        assertThat(day(SUNDAY, List.of(), null, null).dayShape()).isEqualTo(DayShape.SUNDAY);
    }

    @Test
    void treatsABankHolidayAsItsOwnKindOfDay() {
        assertThat(day(BANK_HOLIDAY, List.of(), null, null).dayShape()).isEqualTo(DayShape.BANK_HOLIDAY);
    }

    // --- the shoot window -------------------------------------------------------------------------------

    @Test
    void judgesTheDayOverTheScenesCallAndWrapWhereItHasThem() {
        NoiseDay day = day(WEDNESDAY, List.of(), LocalTime.of(6, 30), LocalTime.of(19, 0));
        assertThat(day.shootWindow()).isEqualTo(new LocalWindow(LocalTime.of(6, 30), LocalTime.of(19, 0)));
        assertThat(day.shootWindowAssumed()).isFalse();
    }

    @Test
    void fallsBackToAWorkingDayWhenTheSceneHasNoCallTime() {
        NoiseDay day = day(WEDNESDAY, List.of(), null, LocalTime.of(19, 0));
        assertThat(day.shootWindow()).isEqualTo(QuietHoursPlanner.DEFAULT_SHOOT_DAY);
        assertThat(day.shootWindowAssumed()).isTrue();
    }

    @Test
    void fallsBackToAWorkingDayWhenWrapIsNotAfterCall() {
        // An overnight shoot wrapping the next morning is not a window this day can hold.
        NoiseDay day = day(WEDNESDAY, List.of(), LocalTime.of(22, 0), LocalTime.of(5, 0));
        assertThat(day.shootWindowAssumed()).isTrue();
    }

    // --- building sites ----------------------------------------------------------------------------------

    @Test
    void expectsABuildingSiteDuringTheHoursCouncilsPermit() {
        NoiseDay day = day(WEDNESDAY, List.of(source(PlaceKind.CONSTRUCTION, "Site hoarding", 90)),
                LocalTime.of(6, 0), LocalTime.of(20, 0));
        assertThat(day.sources()).singleElement().satisfies(site -> {
            assertThat(site.kind()).isEqualTo("CONSTRUCTION");
            assertThat(site.windows()).containsExactly(LocalWindow.of(8, 0, 18, 0));
            assertThat(site.assumed()).isTrue();
            assertThat(site.basis()).contains("not national law");
        });
        // Clear before the site starts and after it stops.
        assertThat(day.quiet()).containsExactlyInAnyOrder(
                LocalWindow.of(6, 0, 8, 0), LocalWindow.of(18, 0, 20, 0));
    }

    @Test
    void stopsABuildingSiteAtOneOnASaturday() {
        NoiseDay day = day(SATURDAY, List.of(source(PlaceKind.CONSTRUCTION, "Site hoarding", 90)),
                LocalTime.of(8, 0), LocalTime.of(18, 0));
        assertThat(day.sources().get(0).windows()).containsExactly(LocalWindow.of(8, 0, 13, 0));
        assertThat(day.quiet()).containsExactly(LocalWindow.of(13, 0, 18, 0));
    }

    @Test
    void expectsNoBuildingWorkOnASundayOrABankHoliday() {
        for (LocalDate date : List.of(SUNDAY, BANK_HOLIDAY)) {
            NoiseDay day = day(date, List.of(source(PlaceKind.CONSTRUCTION, "Site hoarding", 90)),
                    LocalTime.of(8, 0), LocalTime.of(18, 0));
            assertThat(day.sources().get(0).windows()).as("%s", date).isEmpty();
            assertThat(day.clear()).as("%s", date).isTrue();
            assertThat(day.quiet()).as("%s", date).containsExactly(LocalWindow.of(8, 0, 18, 0));
        }
    }

    // --- schools ------------------------------------------------------------------------------------------

    @Test
    void expectsASchoolAtArrivalBreakLunchAndPickUp() {
        NoiseDay day = day(WEDNESDAY, List.of(source(PlaceKind.SCHOOL, "St Mary's Primary", 180)),
                LocalTime.of(7, 0), LocalTime.of(18, 0));
        assertThat(day.sources().get(0).windows()).containsExactly(
                LocalWindow.of(8, 15, 9, 15),
                LocalWindow.of(10, 30, 11, 0),
                LocalWindow.of(12, 0, 13, 30),
                LocalWindow.of(15, 0, 16, 0));
        // The gaps between them are the windows a sound recordist can use.
        assertThat(day.quiet()).contains(
                LocalWindow.of(7, 0, 8, 15),
                LocalWindow.of(9, 15, 10, 30),
                LocalWindow.of(13, 30, 15, 0),
                LocalWindow.of(16, 0, 18, 0));
    }

    @Test
    void expectsASchoolToBeClosedAtTheWeekendAndSaysSo() {
        NoiseDay day = day(SUNDAY, List.of(source(PlaceKind.SCHOOL, "St Mary's Primary", 180)), null, null);
        assertThat(day.sources()).singleElement().satisfies(school -> {
            assertThat(school.windows()).isEmpty();
            assertThat(school.basis()).contains("closed on a Sunday");
        });
    }

    // --- sources with no rhythm ------------------------------------------------------------------------------

    @Test
    void leavesNoQuietWindowUnderAMainRoad() {
        NoiseDay day = day(WEDNESDAY, List.of(source(PlaceKind.MAJOR_ROAD, "A40", 70)),
                LocalTime.of(8, 0), LocalTime.of(18, 0));
        assertThat(day.sources().get(0).allDay()).isTrue();
        assertThat(day.quiet()).isEmpty();
        assertThat(day.coveredMinutes()).isEqualTo(600);
        assertThat(day.clear()).isFalse();
    }

    @Test
    void marksARailwayAsAllDayToo() {
        NoiseDay day = day(SUNDAY, List.of(source(PlaceKind.RAILWAY, null, 120)), null, null);
        assertThat(day.sources().get(0).allDay()).isTrue();
        assertThat(day.sources().get(0).name()).isNull();
    }

    // --- several sources together ------------------------------------------------------------------------------

    @Test
    void mergesOverlappingSourcesIntoOneBusyStretch() {
        NoiseDay day = day(WEDNESDAY, List.of(
                        source(PlaceKind.CONSTRUCTION, "Site hoarding", 90),
                        source(PlaceKind.SCHOOL, "St Mary's Primary", 180)),
                LocalTime.of(7, 0), LocalTime.of(20, 0));
        // The school's windows all sit inside the site's 8-6, so the busy stretch is the site's.
        assertThat(day.coveredMinutes()).isEqualTo(600);
        // Longest first: the two hours after the site stops, then the hour before it starts.
        assertThat(day.quiet()).containsExactly(
                LocalWindow.of(18, 0, 20, 0), LocalWindow.of(7, 0, 8, 0));
    }

    @Test
    void findsTheGapASundayLeavesBetweenChurchAndPub() {
        NoiseDay day = day(SUNDAY, List.of(
                        source(PlaceKind.PLACE_OF_WORSHIP, "All Saints", 110),
                        source(PlaceKind.NIGHTLIFE, "The Crown", 60)),
                LocalTime.of(7, 0), LocalTime.of(20, 0));
        // Church 8:00-12:30 and 17:30-19:00, pub from noon: 12:00 onwards is covered either way.
        assertThat(day.quiet()).containsExactly(LocalWindow.of(7, 0, 8, 0));
    }

    @Test
    void putsTheLongestQuietWindowFirst() {
        NoiseDay day = day(WEDNESDAY, List.of(source(PlaceKind.CONSTRUCTION, "Site hoarding", 90)),
                LocalTime.of(5, 0), LocalTime.of(19, 0));
        assertThat(day.quiet()).containsExactly(
                LocalWindow.of(5, 0, 8, 0),   // three hours
                LocalWindow.of(18, 0, 19, 0)); // one hour
    }

    @Test
    void dropsAGapTooShortToShootIn() {
        // The pub opens at six, the site stops at six: no gap at all between them.
        NoiseDay fiveMinutes = QuietHoursPlanner.days(List.of(WEDNESDAY),
                List.of(source(PlaceKind.CONSTRUCTION, "Site hoarding", 90)),
                LocalTime.of(7, 55), LocalTime.of(18, 0), 15).get(0);
        assertThat(fiveMinutes.quiet()).isEmpty();

        NoiseDay generous = QuietHoursPlanner.days(List.of(WEDNESDAY),
                List.of(source(PlaceKind.CONSTRUCTION, "Site hoarding", 90)),
                LocalTime.of(7, 55), LocalTime.of(18, 0), 5).get(0);
        assertThat(generous.quiet()).containsExactly(LocalWindow.of(7, 55, 8, 0));
    }

    @Test
    void callsADayWithNoSourcesAtAllClear() {
        NoiseDay day = day(WEDNESDAY, List.of(), LocalTime.of(8, 0), LocalTime.of(18, 0));
        assertThat(day.clear()).isTrue();
        assertThat(day.quiet()).containsExactly(LocalWindow.of(8, 0, 18, 0));
        assertThat(day.sources()).isEmpty();
    }

    @Test
    void keepsTheSourcesItWasGivenEvenWhenTheyAreSilent() {
        NoiseDay day = day(SUNDAY, List.of(
                source(PlaceKind.CONSTRUCTION, "Site hoarding", 90),
                source(PlaceKind.SCHOOL, "St Mary's Primary", 180)), null, null);
        assertThat(day.sources()).extracting(NoiseDay.SourceDay::kind, NoiseDay.SourceDay::distanceMeters)
                .containsExactly(tuple("CONSTRUCTION", 90), tuple("SCHOOL", 180));
    }

    @Test
    void worksOutEveryDayOfTheWindowInOrder() {
        List<LocalDate> week = WEDNESDAY.datesUntil(WEDNESDAY.plusDays(5)).toList();
        List<NoiseDay> days = QuietHoursPlanner.days(week,
                List.of(source(PlaceKind.CONSTRUCTION, "Site hoarding", 90)), null, null, 15);
        assertThat(days).extracting(NoiseDay::date).containsExactlyElementsOf(week);
        // Wednesday to Friday are full days, Saturday a half day, Sunday nothing.
        assertThat(days).extracting(NoiseDay::coveredMinutes).containsExactly(600L, 600L, 600L, 300L, 0L);
    }

    // --- the interval arithmetic itself ----------------------------------------------------------------------

    @Test
    void joinsWindowsThatTouch() {
        assertThat(QuietHoursPlanner.merge(List.of(LocalWindow.of(9, 0, 10, 0), LocalWindow.of(10, 0, 11, 0))))
                .containsExactly(LocalWindow.of(9, 0, 11, 0));
    }

    @Test
    void swallowsAWindowInsideAnother() {
        assertThat(QuietHoursPlanner.merge(List.of(LocalWindow.of(9, 0, 17, 0), LocalWindow.of(10, 0, 11, 0))))
                .containsExactly(LocalWindow.of(9, 0, 17, 0));
    }

    @Test
    void leavesSeparateWindowsSeparate() {
        assertThat(QuietHoursPlanner.merge(List.of(LocalWindow.of(13, 0, 14, 0), LocalWindow.of(9, 0, 10, 0))))
                .containsExactly(LocalWindow.of(9, 0, 10, 0), LocalWindow.of(13, 0, 14, 0));
    }

    @Test
    void busyAndQuietAlwaysFillTheShootWindowExactly() {
        NoiseDay day = day(WEDNESDAY, List.of(
                        source(PlaceKind.SCHOOL, "St Mary's Primary", 180),
                        source(PlaceKind.PLACE_OF_WORSHIP, "All Saints", 110)),
                LocalTime.of(7, 0), LocalTime.of(20, 0));
        long quiet = day.quiet().stream().mapToLong(LocalWindow::minutes).sum();
        assertThat(quiet + day.coveredMinutes()).isEqualTo(day.shootWindow().minutes());
    }

    @Test
    void rejectsAWindowThatEndsBeforeItStarts() {
        assertThatThrownBy(() -> new LocalWindow(LocalTime.of(10, 0), LocalTime.of(9, 0)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("must end after it starts");
    }
}
