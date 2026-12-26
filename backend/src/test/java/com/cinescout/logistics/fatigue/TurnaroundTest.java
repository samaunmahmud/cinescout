package com.cinescout.logistics.fatigue;

import com.cinescout.logistics.fatigue.Turnaround.Day;
import com.cinescout.logistics.fatigue.Turnaround.Report;
import com.cinescout.logistics.fatigue.Turnaround.Rest;
import com.cinescout.logistics.fatigue.Turnaround.Run;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TurnaroundTest {

    private static Day day(String date, String call, String wrap, Integer moveIn) {
        return new Day(LocalDate.parse(date), LocalTime.parse(call), LocalTime.parse(wrap), "Brighton Pier", moveIn);
    }

    @Test
    void aWrapBeforeTheCallIsTheNextMorningRatherThanANegativeDay() {
        // A nine in the evening call wrapping at four is a night shoot, and the Friday that runs
        // into Saturday arrives the same way. Read naively it is a minus-seventeen-hour day.
        Day nightShoot = day("2027-03-05", "09:00", "04:00", null);

        assertThat(nightShoot.worked()).isEqualTo(Duration.ofHours(19));
        assertThat(nightShoot.wrappedAt().toLocalDate()).isEqualTo(LocalDate.parse("2027-03-06"));
    }

    @Test
    void anOrdinaryDayIsWrapMinusCall() {
        assertThat(day("2027-03-01", "07:00", "22:00", null).worked()).isEqualTo(Duration.ofHours(15));
    }

    @Test
    void theTravelTheAgreementsLeaveOutIsTakenOff() {
        // The clock starts at wrap and stops at call, and travel sits inside it as though it were
        // rest. Ten and a half hours with a three-hour move in it is seven and a half.
        Rest rest = Turnaround.rest(day("2027-03-01", "07:00", "20:00", null), day("2027-03-02", "06:30", "18:00", 180));

        assertThat(rest.onPaper()).isEqualTo(Duration.ofMinutes(630));
        assertThat(rest.travelTaken()).isEqualTo(Duration.ofHours(3));
        assertThat(rest.afterTravel()).isEqualTo(Duration.ofMinutes(450));
        assertThat(rest.breachesFloor()).isFalse();
        assertThat(rest.travelBreaks()).isTrue();
    }

    @Test
    void theMoveIsCountedOnceBecauseItIsTravelledToGetThereAndNotBack() {
        // Doubling it would overstate the trouble on exactly the days that have least rest.
        Rest rest = Turnaround.rest(day("2027-03-01", "07:00", "20:00", 60), day("2027-03-02", "06:30", "18:00", 90));

        assertThat(rest.travelTaken()).isEqualTo(Duration.ofMinutes(90));
    }

    @Test
    void aTurnaroundAlreadyUnderTenIsABreachRatherThanATravelProblem() {
        // Counting it twice would overstate the trouble, and the fix is different: one is the
        // schedule, the other is where people are sleeping.
        Rest rest = Turnaround.rest(day("2027-03-01", "07:00", "22:00", 45), day("2027-03-02", "07:00", "22:00", 45));

        assertThat(rest.onPaper()).isEqualTo(Duration.ofHours(9));
        assertThat(rest.breachesFloor()).isTrue();
        assertThat(rest.travelBreaks()).isFalse();
    }

    @Test
    void unknownTravelIsLeftOutRatherThanGuessedAt() {
        Rest rest = Turnaround.rest(day("2027-03-01", "07:00", "20:00", null), day("2027-03-02", "07:00", "18:00", null));

        assertThat(rest.afterTravel()).isNull();
        assertThat(rest.travelTaken()).isNull();
        assertThat(rest.travelBreaks()).isFalse();
    }

    @Test
    void aMoveIntoADayThatIsNotKnownIsLeftOutEvenIfThePreviousOneWas() {
        Rest rest = Turnaround.rest(day("2027-03-01", "07:00", "20:00", 60), day("2027-03-02", "07:00", "18:00", null));

        assertThat(rest.travelTaken()).isNull();
        assertThat(rest.afterTravel()).isNull();
    }

    @Test
    void theWeekThatKilledSomebodyIsReadBackOutOfTheSchedule() {
        // Four long days and then a nineteen-hour Friday is the pattern the campaign to cap the
        // working day was started after. A tool that holds the call sheet can see it weeks ahead.
        List<Day> week = List.of(
                day("2027-03-01", "07:00", "22:00", 45),
                day("2027-03-02", "07:00", "22:30", 45),
                day("2027-03-03", "07:30", "23:00", 45),
                day("2027-03-04", "08:00", "23:30", 45),
                day("2027-03-05", "09:00", "04:00", 45));

        Report report = Turnaround.read(week);

        assertThat(report.overFourteen()).isEqualTo(5);
        assertThat(report.breaches()).isEqualTo(4);
        assertThat(report.days().get(0).worked()).isEqualTo(Duration.ofHours(19));
        assertThat(report.days().get(0).overnight()).isTrue();
        assertThat(report.runs()).hasSize(1);
        assertThat(report.runs().get(0).days()).isEqualTo(5);
        assertThat(report.summary()).contains("4 turnarounds under the ten hours");
        assertThat(report.summary()).contains("the longest being 19h");
    }

    @Test
    void aDayOffBreaksTheRunBecauseThatIsWhatADayOffIsFor() {
        List<Day> days = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            days.add(day(LocalDate.parse("2027-05-01").plusDays(i).toString(), "07:00", "21:00", null));
        }
        for (int i = 0; i < 3; i++) {
            days.add(day(LocalDate.parse("2027-05-06").plusDays(i).toString(), "07:00", "21:00", null));
        }

        List<Run> runs = Turnaround.read(days).runs();

        assertThat(runs).hasSize(2);
        assertThat(runs).allSatisfy(run -> assertThat(run.days()).isEqualTo(3));
    }

    @Test
    void twoLongDaysInARowAreNotYetARun() {
        List<Day> days = List.of(day("2027-05-01", "07:00", "21:00", null), day("2027-05-02", "07:00", "21:00", null));

        assertThat(Turnaround.read(days).runs()).isEmpty();
    }

    @Test
    void aScheduleThatIsFineSaysSoRatherThanSayingNothing() {
        List<Day> days = List.of(day("2027-04-01", "08:00", "18:00", 20), day("2027-04-02", "08:00", "18:00", 20));

        Report report = Turnaround.read(days);

        assertThat(report.breaches()).isZero();
        assertThat(report.overTwelve()).isZero();
        assertThat(report.summary()).isEqualTo(
                "Every day is inside twelve hours and every turnaround clears ten, the unit moves included.");
    }

    @Test
    void aDayWithNoCallOrWrapIsSkippedRatherThanGuessedAt() {
        List<Day> days = List.of(
                new Day(LocalDate.parse("2027-04-01"), null, null, "Studio", null),
                day("2027-04-02", "08:00", "18:00", null));

        Report report = Turnaround.read(days);

        assertThat(report.days()).hasSize(1);
        assertThat(report.rests()).isEmpty();
    }

    @Test
    void nothingToMeasureSaysSo() {
        assertThat(Turnaround.read(List.of()).summary()).contains("nothing to measure");
        assertThat(Turnaround.read(List.of(new Day(LocalDate.parse("2027-04-01"), null, null, "Studio", null)))
                .summary()).contains("nothing to measure");
    }

    @Test
    void theDaysAreGivenLongestFirstAndTheRestsShortestFirst() {
        // Whoever is reading this wants the worst one, not the first one.
        List<Day> days = List.of(
                day("2027-06-01", "08:00", "17:00", null),
                day("2027-06-02", "06:00", "23:00", null),
                day("2027-06-03", "08:00", "19:00", null));

        Report report = Turnaround.read(days);

        assertThat(report.days().get(0).date()).isEqualTo(LocalDate.parse("2027-06-02"));
        assertThat(report.rests().get(0).onPaper()).isLessThanOrEqualTo(report.rests().get(1).onPaper());
    }

    @Test
    void daysOutOfOrderAreSortedRatherThanMeasuredAsGiven() {
        List<Day> jumbled = List.of(day("2027-07-03", "07:00", "20:00", null), day("2027-07-01", "07:00", "20:00", null));

        assertThat(Turnaround.read(jumbled).rests()).hasSize(1);
        assertThat(Turnaround.read(jumbled).rests().get(0).from()).isEqualTo(LocalDate.parse("2027-07-01"));
    }

    @ParameterizedTest(name = "{0} minutes reads as {1}")
    @CsvSource({
            "600,  10h",
            "630,  '10h 30m'",
            "45,   '45 min'",
            "0,    '0 min'",
            "-90,  '-1h 30m'",
    })
    void durationsReadTheWayACallSheetDoes(long minutes, String expected) {
        assertThat(Turnaround.plain(Duration.ofMinutes(minutes))).isEqualTo(expected);
    }

    @Test
    void everyReportSaysWhatItIsNot() {
        // The prep before the call and the wrap after it are on top of these hours, and nothing
        // here scores anybody's fatigue.
        Report report = Turnaround.read(List.of(day("2027-04-01", "08:00", "18:00", null)));

        assertThat(report.limitation()).contains("not the hours anybody works");
        assertThat(report.limitation()).contains("Nothing here scores fatigue");
        assertThat(report.limitation()).contains("your own agreement");
        // The commute between base and bed is on top of all of this and is not known here, so the
        // figures are the most rest available rather than the rest taken.
        assertThat(report.limitation()).contains("the most rest available rather than the rest taken");
    }
}
