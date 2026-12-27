package com.cinescout.logistics.minors;

import com.cinescout.logistics.minors.ChildHours.Band;
import com.cinescout.logistics.minors.ChildHours.Day;
import com.cinescout.logistics.minors.ChildHours.Finding;
import com.cinescout.logistics.minors.ChildHours.Licence;
import com.cinescout.logistics.minors.ChildHours.Report;
import com.cinescout.logistics.minors.ChildHours.Stretch;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The regulations, read back.
 *
 * <p>Two kinds of test. The hand-written ones below put a number either side of each limit, because
 * the limits are inclusive and an off-by-one in a day's maximum hours is the kind of mistake that
 * would let a production file a schedule it cannot legally shoot. The {@link #workedExamples()}
 * factory then runs every case committed in {@code docs/child-hours/worked-example.json} — the same
 * file {@code tools/child_hours_reference.py} checks against its own independent reading of the
 * regulations, so the documentation, this engine and that one cannot drift apart without a test
 * going red.
 */
class ChildHoursTest {

    private static final LocalDate SHOOT = LocalDate.of(2027, 3, 1);

    /** A licence that is in order, so a test can be about the hours instead. */
    private static final Licence IN_ORDER = new Licence(SHOOT.minusDays(40), true, 0, true, 4);

    private static Stretch at(String from, String to) {
        return new Stretch(LocalTime.parse(from), LocalTime.parse(to));
    }

    private static Report check(LocalDate dateOfBirth, Day... days) {
        return ChildHours.check(dateOfBirth, List.of(days), IN_ORDER);
    }

    private static LocalDate agedOn(int years) {
        return SHOOT.minusYears(years);
    }

    /** Which regulations a report named, for the tests that care about that and not the wording. */
    private static List<String> regulations(Report report) {
        return report.findings().stream().map(Finding::regulation).toList();
    }

    // ------------------------------------------------------------- the bands

    @Test
    @DisplayName("the bands change on the birthday, not at some point in the year")
    void bandBoundaries() {
        assertThat(ChildHours.band(agedOn(5), SHOOT)).isEqualTo(Band.FIVE_TO_EIGHT);
        assertThat(ChildHours.band(agedOn(5).plusDays(1), SHOOT)).isEqualTo(Band.UNDER_FIVE);
        assertThat(ChildHours.band(agedOn(9), SHOOT)).isEqualTo(Band.NINE_AND_OVER);
        assertThat(ChildHours.band(agedOn(9).plusDays(1), SHOOT)).isEqualTo(Band.FIVE_TO_EIGHT);
        assertThat(ChildHours.band(agedOn(0), SHOOT)).isEqualTo(Band.UNDER_FIVE);
    }

    @Test
    @DisplayName("the band is read again each day, so a birthday mid-schedule moves the limits")
    void birthdayDuringTheSchedule() {
        // Turns nine on the second day. Nine and a half hours is lawful on the second and not the first.
        LocalDate turnsNine = LocalDate.of(2018, 3, 2);
        Day longDay = Day.onSet(SHOOT, at("07:00", "16:30"), List.of(), longDayBreaks(), false, List.of());
        Day theNext = Day.onSet(SHOOT.plusDays(1), at("07:00", "16:30"), List.of(), longDayBreaks(), false, List.of());

        List<Finding> hours = ChildHours.check(turnsNine, List.of(longDay, theNext), IN_ORDER).findings().stream()
                .filter(f -> f.regulation().equals("reg 22(1)")).toList();
        assertThat(hours).hasSize(1);
        assertThat(hours.getFirst().date()).isEqualTo(SHOOT);
    }

    /** A meal break and two shorter ones, which is what a day of eight hours or more owes. */
    private static List<Stretch> longDayBreaks() {
        return List.of(at("10:00", "10:45"), at("13:30", "13:45"), at("14:30", "14:45"));
    }

    @Test
    @DisplayName("school leaving age is the last Friday in June of the year the child turns sixteen")
    void leavingDate() {
        // Born in the October after the school year begins: leaves in the June two school years on.
        assertThat(ChildHours.schoolLeavingDate(LocalDate.of(2010, 10, 1))).isEqualTo(LocalDate.of(2027, 6, 25));
        // Born in the August before one begins: the same leaving date as the October child above.
        assertThat(ChildHours.schoolLeavingDate(LocalDate.of(2011, 8, 31))).isEqualTo(LocalDate.of(2027, 6, 25));
        // Born a day later, on the first of September: a whole school year behind them.
        assertThat(ChildHours.schoolLeavingDate(LocalDate.of(2011, 9, 1))).isEqualTo(LocalDate.of(2028, 6, 30));
        // A child who turns sixteen in July still leaves in the June a fortnight before their birthday.
        assertThat(ChildHours.schoolLeavingDate(LocalDate.of(2011, 7, 31))).isEqualTo(LocalDate.of(2027, 6, 25));
    }

    @Test
    @DisplayName("past the leaving date the regulations stop applying and nothing is reported")
    void pastSchoolAge() {
        LocalDate left = LocalDate.of(2011, 3, 1);
        assertThat(ChildHours.ofCompulsorySchoolAge(left, LocalDate.of(2027, 6, 25))).isTrue();
        assertThat(ChildHours.ofCompulsorySchoolAge(left, LocalDate.of(2027, 6, 26))).isFalse();

        Day impossible = Day.onSet(LocalDate.of(2027, 9, 1), at("05:00", "21:00"),
                List.of(at("06:00", "14:00")), List.of(), false, List.of());
        Report report = ChildHours.check(left, List.of(impossible), Licence.unknown());
        assertThat(report.findings()).isEmpty();
        assertThat(report.licensable()).isFalse();
    }

    // ------------------------------------------------------------- the hours

    @Test
    @DisplayName("a day exactly at the limits is clear, and a minute past each one is not")
    void eitherSideOfTheLimits() {
        LocalDate nine = agedOn(10);
        Day exact = Day.onSet(SHOOT, at("07:00", "16:30"),
                List.of(at("07:30", "10:00"), at("11:00", "13:30")), longDayBreaks(), false, List.of());
        assertThat(check(nine, exact).clear()).isTrue();

        // Nine and a half hours present is the limit; nine thirty-one is not.
        Day aMinuteLonger = Day.onSet(SHOOT, at("07:00", "16:31"),
                List.of(at("07:30", "10:00"), at("11:00", "13:30")), longDayBreaks(), false, List.of());
        assertThat(regulations(check(nine, aMinuteLonger))).contains("reg 22(1)");

        // Five hours performing is the limit; five hours and a minute is not.
        Day aMinuteMore = Day.onSet(SHOOT, at("07:00", "16:30"),
                List.of(at("07:30", "10:00"), at("11:00", "13:31")), longDayBreaks(), false, List.of());
        assertThat(regulations(check(nine, aMinuteMore))).contains("reg 22(1)");

        // Two and a half hours in one go is the limit; two thirty-one is not.
        Day aMinuteStraight = Day.onSet(SHOOT, at("07:00", "16:30"),
                List.of(at("07:30", "10:01")), longDayBreaks(), false, List.of());
        assertThat(regulations(check(nine, aMinuteStraight))).contains("reg 22(1)");
    }

    @Test
    @DisplayName("an under-five may not go more than half an hour without a break")
    void theUnderFiveStretch() {
        LocalDate four = agedOn(4);
        Day halfAnHour = Day.onSet(SHOOT, at("08:00", "13:00"),
                List.of(at("08:30", "09:00")), List.of(at("09:00", "09:45")), false, List.of());
        assertThat(check(four, halfAnHour).clear()).isTrue();

        Day oneMore = Day.onSet(SHOOT, at("08:00", "13:00"),
                List.of(at("08:30", "09:01")), List.of(at("09:01", "09:46")), false, List.of());
        assertThat(regulations(check(four, oneMore))).contains("reg 22(1)");
    }

    @Test
    @DisplayName("the window the child may be at the place at all")
    void earliestAndLatest() {
        LocalDate four = agedOn(4);
        LocalDate ten = agedOn(10);

        assertThat(regulations(check(four, Day.onSet(SHOOT, at("06:59", "11:00"),
                List.of(), List.of(), false, List.of())))).contains("reg 21(1)");
        assertThat(regulations(check(four, Day.onSet(SHOOT, at("07:00", "11:00"),
                List.of(), List.of(), false, List.of())))).doesNotContain("reg 21(1)");

        // Ten in the evening for an under-five, eleven for everybody else.
        assertThat(regulations(check(four, Day.onSet(SHOOT, at("17:30", "22:01"),
                List.of(), List.of(at("19:00", "19:45")), false, List.of())))).contains("reg 21(1)");
        assertThat(regulations(check(ten, Day.onSet(SHOOT, at("17:30", "22:01"),
                List.of(), List.of(at("19:00", "19:45")), false, List.of())))).doesNotContain("reg 21(1)");
        assertThat(regulations(check(ten, Day.onSet(SHOOT, at("16:00", "23:01"),
                List.of(), longDayBreaks(), false, List.of())))).contains("reg 21(1)");
    }

    // ------------------------------------------------------------ the breaks

    @Test
    @DisplayName("more than four hours owes a meal break and a short one; eight hours owes another")
    void breaksByLengthOfDay() {
        LocalDate ten = agedOn(10);

        // Four hours exactly: reg 23(2) asks for more than four, so nothing is owed.
        assertThat(check(ten, Day.onSet(SHOOT, at("09:00", "13:00"),
                List.of(), List.of(), false, List.of())).clear()).isTrue();

        // A minute more, and the meal break and one short break fall due.
        assertThat(regulations(check(ten, Day.onSet(SHOOT, at("09:00", "13:01"),
                List.of(), List.of(), false, List.of())))).contains("reg 23(2)");

        // Five hours with the meal break but nothing else.
        assertThat(regulations(check(ten, Day.onSet(SHOOT, at("09:00", "14:00"),
                List.of(), List.of(at("12:00", "12:45")), false, List.of())))).contains("reg 23(2)");

        // Five hours, properly broken up.
        assertThat(check(ten, Day.onSet(SHOOT, at("09:00", "14:00"), List.of(),
                List.of(at("12:00", "12:45"), at("13:00", "13:15")), false, List.of())).clear()).isTrue();

        // Eight hours with a meal break and only one short break: the second short break is due.
        assertThat(regulations(check(ten, Day.onSet(SHOOT, at("08:00", "16:00"), List.of(),
                List.of(at("12:00", "12:45"), at("14:00", "14:15")), false, List.of()))))
                .contains("reg 23(3)");

        // And with both.
        assertThat(check(ten, Day.onSet(SHOOT, at("08:00", "16:00"), List.of(),
                List.of(at("12:00", "12:45"), at("14:00", "14:15"), at("15:00", "15:15")), false, List.of()))
                .clear()).isTrue();
    }

    @Test
    @DisplayName("a long break is the meal break and is not also one of the short ones")
    void theMealBreakIsSpentOnce() {
        // One break of an hour, on a day of more than four hours. It is the meal break, and the
        // fifteen-minute break reg 23(2) asks for on top of it is still missing.
        List<Finding> findings = check(agedOn(10), Day.onSet(SHOOT, at("09:00", "14:00"),
                List.of(), List.of(at("12:00", "13:00")), false, List.of())).findings();
        assertThat(findings).extracting(Finding::regulation).contains("reg 23(2)");
        assertThat(findings).hasSize(1);
    }

    @Test
    @DisplayName("every break an under-five gets must be at least a quarter of an hour")
    void underFiveBreaks() {
        LocalDate four = agedOn(4);
        assertThat(regulations(check(four, Day.onSet(SHOOT, at("08:00", "11:00"),
                List.of(), List.of(at("09:00", "09:10")), false, List.of())))).contains("reg 23(1)(a)");

        // Four hours or more needs a three-quarter-hour break for a meal.
        assertThat(regulations(check(four, Day.onSet(SHOOT, at("08:00", "12:00"),
                List.of(), List.of(at("09:00", "09:30")), false, List.of())))).contains("reg 23(1)(a)");
        assertThat(check(four, Day.onSet(SHOOT, at("08:00", "12:00"),
                List.of(), List.of(at("09:00", "09:45")), false, List.of())).clear()).isTrue();
    }

    // -------------------------------------------------------- days and nights

    @Test
    @DisplayName("twelve hours overnight is the floor; under fourteen is worth saying")
    void overnight() {
        LocalDate ten = agedOn(10);
        Report tight = ChildHours.check(ten, List.of(
                Day.onSet(SHOOT, at("12:00", "20:00"), List.of(), longDayBreaks(), false, List.of()),
                Day.onSet(SHOOT.plusDays(1), at("07:00", "15:00"), List.of(), longDayBreaks(), false, List.of())),
                IN_ORDER);
        assertThat(tight.breaches()).extracting(Finding::regulation).contains("reg 24");

        Report thirteen = ChildHours.check(ten, List.of(
                Day.onSet(SHOOT, at("10:00", "18:00"), List.of(), longDayBreaks(), false, List.of()),
                Day.onSet(SHOOT.plusDays(1), at("07:00", "15:00"), List.of(), longDayBreaks(), false, List.of())),
                IN_ORDER);
        assertThat(thirteen.breaches()).isEmpty();
        assertThat(thirteen.advisories()).extracting(Finding::regulation).contains("reg 24 (DfE advice)");

        Report fourteen = ChildHours.check(ten, List.of(
                Day.onSet(SHOOT, at("09:00", "17:00"), List.of(), longDayBreaks(), false, List.of()),
                Day.onSet(SHOOT.plusDays(1), at("07:00", "15:00"), List.of(), longDayBreaks(), false, List.of())),
                IN_ORDER);
        assertThat(fourteen.findings()).isEmpty();
    }

    @Test
    @DisplayName("six days in a row is allowed and seven is not, and a gap starts the count again")
    void consecutiveDays() {
        LocalDate ten = agedOn(10);
        assertThat(ChildHours.check(ten, inARow(ten, 6, 0), IN_ORDER).clear()).isTrue();
        assertThat(ChildHours.check(ten, inARow(ten, 7, 0), IN_ORDER).breaches())
                .extracting(Finding::regulation).contains("reg 26");

        // Six days, a day off, then six more: two runs of six rather than one of twelve.
        List<Day> twoRuns = new ArrayList<>(inARow(ten, 6, 0));
        twoRuns.addAll(inARow(ten, 6, 7));
        assertThat(ChildHours.check(ten, twoRuns, IN_ORDER).clear()).isTrue();
    }

    private static List<Day> inARow(LocalDate dateOfBirth, int howMany, int startingAfter) {
        List<Day> days = new ArrayList<>();
        for (int i = 0; i < howMany; i++) {
            days.add(Day.onSet(SHOOT.plusDays(startingAfter + i), at("09:00", "13:00"),
                    List.of(at("10:00", "11:00")), List.of(), false, List.of()));
        }
        return days;
    }

    // --------------------------------------------------------- the licence

    @Test
    @DisplayName("twenty-one days' notice, counted to the first day")
    void licenceNotice() {
        LocalDate ten = agedOn(10);
        Day day = Day.onSet(SHOOT, at("09:00", "13:00"), List.of(), List.of(), false, List.of());

        Report onTime = ChildHours.check(ten, List.of(day),
                new Licence(SHOOT.minusDays(21), true, 0, true, 1));
        assertThat(onTime.clear()).isTrue();

        Report late = ChildHours.check(ten, List.of(day),
                new Licence(SHOOT.minusDays(20), true, 0, true, 1));
        assertThat(late.breaches()).extracting(Finding::regulation).contains("reg 4(2)");

        Report none = ChildHours.check(ten, List.of(day), Licence.unknown());
        assertThat(none.breaches()).extracting(Finding::regulation).contains("reg 4(2)");
        // The finding carries the date the application has to be in by, which is the useful part.
        assertThat(none.breaches().getFirst().message()).contains(SHOOT.minusDays(21).toString());
    }

    @Test
    @DisplayName("unpaid and under four days in six months needs no licence at all")
    void theFourDayRule() {
        LocalDate ten = agedOn(10);
        Day day = Day.onSet(SHOOT, at("09:00", "13:00"), List.of(), List.of(), false, List.of());
        Licence unpaid = new Licence(null, false, 2, false, 1);

        Report third = ChildHours.check(ten, List.of(day), unpaid);
        assertThat(third.licensable()).isFalse();
        assertThat(third.findings()).isEmpty();

        Report fourth = ChildHours.check(ten, List.of(day), new Licence(null, false, 3, false, 1));
        assertThat(fourth.licensable()).isTrue();
        assertThat(fourth.breaches()).extracting(Finding::regulation).contains("reg 4(2)");

        // Paid work is licensable however few the days.
        assertThat(ChildHours.check(ten, List.of(day), new Licence(null, true, 0, false, 1)).licensable()).isTrue();
        // So is anything that takes the child out of school.
        assertThat(ChildHours.check(ten, List.of(day), new Licence(null, false, 0, true, 1)).licensable()).isTrue();
        // The days in the plan count towards the four as well as the days already behind them.
        assertThat(ChildHours.check(ten, inARow(ten, 4, 0), new Licence(null, false, 0, false, 1))
                .licensable()).isTrue();
    }

    @Test
    @DisplayName("twelve children to a chaperone, and the thirteenth is a breach")
    void chaperones() {
        LocalDate ten = agedOn(10);
        Day day = Day.onSet(SHOOT, at("09:00", "13:00"), List.of(), List.of(), false, List.of());
        assertThat(ChildHours.check(ten, List.of(day), new Licence(SHOOT.minusDays(30), true, 0, true, 12))
                .clear()).isTrue();
        assertThat(ChildHours.check(ten, List.of(day), new Licence(SHOOT.minusDays(30), true, 0, true, 13))
                .breaches()).extracting(Finding::regulation).contains("reg 15(3)(a)");
    }

    // ------------------------------------------------------------- tuition

    @Test
    @DisplayName("three hours of tuition on a school day, in pieces of half an hour or more")
    void tuition() {
        LocalDate ten = agedOn(10);
        Day schoolDay = new Day(SHOOT, at("08:00", "16:00"), List.of(), longDayBreaks(),
                true, List.of(180), false, false);
        assertThat(ChildHours.check(ten, List.of(schoolDay), IN_ORDER).breaches()).isEmpty();

        Day half = new Day(SHOOT, at("08:00", "16:00"), List.of(), longDayBreaks(),
                true, List.of(90), false, false);
        assertThat(ChildHours.check(ten, List.of(half), IN_ORDER).breaches())
                .extracting(Finding::regulation).contains("reg 13(3)(e)");

        // Six twenty-minute periods are two hours on paper and nothing in law.
        Day chopped = new Day(SHOOT, at("08:00", "16:00"), List.of(), longDayBreaks(),
                true, List.of(20, 20, 20, 20, 20, 20), false, false);
        Report report = ChildHours.check(ten, List.of(chopped), IN_ORDER);
        assertThat(report.breaches()).extracting(Finding::regulation).contains("reg 13(3)(e)");
        assertThat(report.advisories()).extracting(Finding::regulation).contains("reg 13(5)");

        // Not a school day: nothing is due.
        Day saturday = new Day(SHOOT, at("08:00", "16:00"), List.of(), longDayBreaks(),
                false, List.of(), false, false);
        assertThat(ChildHours.check(ten, List.of(saturday), IN_ORDER).findings()).isEmpty();
    }

    @Test
    @DisplayName("tuition given away from the place still eats into the hours the child may be there")
    void tuitionCountsTowardsTheHours() {
        LocalDate ten = agedOn(10);
        // Nine and a half hours at the place is the limit. Three hours of tuition given somewhere
        // else on top of it puts the day over, even though the child was only on set for the nine.
        Day day = new Day(SHOOT, at("07:00", "16:30"), List.of(), longDayBreaks(),
                false, List.of(), false, false);
        assertThat(ChildHours.check(ten, List.of(day), IN_ORDER).clear()).isTrue();
        assertThat(day.presentMinutes()).isEqualTo(570);

        Day withTuition = new Day(SHOOT, at("07:00", "16:30"), List.of(), longDayBreaks(),
                false, List.of(180), false, false);
        // The three hours fit inside the nine and a half, so they are not added twice.
        assertThat(withTuition.presentMinutes()).isEqualTo(570);

        Day shortDayLongTuition = new Day(SHOOT, at("09:00", "11:00"), List.of(), List.of(),
                false, List.of(180), false, false);
        // Two hours at the place and three of tuition: an hour of it was somewhere else.
        assertThat(shortDayLongTuition.presentMinutes()).isEqualTo(180);
    }

    // ---------------------------------------------------- two performances

    @Test
    @DisplayName("the gap between performances is a rule about performances, not about takes")
    void betweenPerformances() {
        LocalDate ten = agedOn(10);
        List<Stretch> twoShows = List.of(at("14:00", "16:00"), at("17:00", "19:00"));
        List<Stretch> breaks = List.of(at("16:00", "16:45"), at("19:00", "19:15"), at("20:00", "20:15"));

        // Takes within one engagement: an hour between them is ordinary waiting.
        Day takes = new Day(SHOOT, at("13:00", "21:00"), twoShows, breaks, false, List.of(), false, false);
        assertThat(ChildHours.check(ten, List.of(takes), IN_ORDER).clear()).isTrue();

        // The same clock times, declared as two performances: an hour and a half is due.
        Day shows = new Day(SHOOT, at("13:00", "21:00"), twoShows, breaks, false, List.of(), true, false);
        assertThat(ChildHours.check(ten, List.of(shows), IN_ORDER).breaches())
                .extracting(Finding::regulation).contains("reg 23(4)");

        // Where the first ran under an hour at the same place, forty-five minutes will do.
        List<Stretch> shortFirst = List.of(at("14:00", "14:45"), at("15:30", "17:00"));
        Day relieved = new Day(SHOOT, at("13:00", "21:00"), shortFirst, breaks, false, List.of(), true, true);
        assertThat(ChildHours.check(ten, List.of(relieved), IN_ORDER).clear()).isTrue();

        // Forty-four minutes will not.
        List<Stretch> tooTight = List.of(at("14:00", "14:45"), at("15:29", "17:00"));
        Day under = new Day(SHOOT, at("13:00", "21:00"), tooTight, breaks, false, List.of(), true, true);
        assertThat(ChildHours.check(ten, List.of(under), IN_ORDER).breaches())
                .extracting(Finding::regulation).contains("reg 23(5)");
    }

    @Test
    @DisplayName("a wrap past midnight is the next morning, not a negative day")
    void wrapPastMidnight() {
        assertThat(at("22:00", "02:00").minutes()).isEqualTo(4 * 60);
        assertThat(at("09:00", "17:00").minutes()).isEqualTo(8 * 60);
    }

    @Test
    void aDayNeedsADateAndHours() {
        assertThatThrownBy(() -> Day.onSet(null, at("09:00", "10:00"), List.of(), List.of(), false, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ChildHours.check(null, List.of(), Licence.unknown()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("nothing to check is not a clean bill of health")
    void noDays() {
        Report report = ChildHours.check(agedOn(10), List.of(), IN_ORDER);
        assertThat(report.daysChecked()).isZero();
        assertThat(report.licensable()).isFalse();
    }

    // ------------------------------------------------------ worked examples

    /**
     * Every case in {@code docs/child-hours/worked-example.json}, which
     * {@code tools/child_hours_reference.py} checks against a second reading of the regulations in
     * CI. If this engine and that one ever part company, one of these two jobs goes red.
     */
    @TestFactory
    @DisplayName("the worked examples in the documentation")
    List<DynamicTest> workedExamples() throws IOException {
        JsonNode cases = new ObjectMapper().readTree(Files.readString(examplesFile())).get("cases");
        List<DynamicTest> tests = new ArrayList<>();
        for (JsonNode one : cases) {
            tests.add(DynamicTest.dynamicTest(one.get("name").asText(), () -> {
                Report report = ChildHours.check(
                        LocalDate.parse(one.get("dateOfBirth").asText()),
                        days(one.get("days")),
                        licence(one.get("licence")));
                JsonNode expect = one.get("expect");
                assertThat(report.licensable()).isEqualTo(expect.get("licensable").asBoolean());
                assertThat(report.findings())
                        .extracting(f -> f.severity() + "|" + (f.date() == null ? "-" : f.date())
                                + "|" + f.regulation())
                        .containsExactlyInAnyOrderElementsOf(expected(expect.get("findings")));
            }));
        }
        return tests;
    }

    private static List<String> expected(JsonNode findings) {
        List<String> wanted = new ArrayList<>();
        for (JsonNode finding : findings) {
            JsonNode date = finding.get("date");
            wanted.add(finding.get("severity").asText() + "|"
                    + (date == null || date.isNull() ? "-" : date.asText()) + "|"
                    + finding.get("regulation").asText());
        }
        return wanted;
    }

    private static Licence licence(JsonNode node) {
        JsonNode sent = node.get("applicationSentOn");
        return new Licence(
                sent == null || sent.isNull() ? null : LocalDate.parse(sent.asText()),
                node.get("paid").asBoolean(),
                node.get("performanceDaysInLastSixMonths").asInt(),
                node.get("missesSchool").asBoolean(),
                node.get("childrenPerChaperone").asInt());
    }

    private static List<Day> days(JsonNode node) {
        List<Day> days = new ArrayList<>();
        for (JsonNode day : node) {
            List<Integer> tuition = new ArrayList<>();
            if (day.hasNonNull("tuitionPeriodsMinutes")) {
                day.get("tuitionPeriodsMinutes").forEach(minutes -> tuition.add(minutes.asInt()));
            }
            days.add(new Day(
                    LocalDate.parse(day.get("date").asText()),
                    stretch(day.get("present")),
                    stretches(day.get("performing")),
                    stretches(day.get("breaks")),
                    day.path("schoolDay").asBoolean(false),
                    tuition,
                    day.path("separatePerformances").asBoolean(false),
                    day.path("sameVenueBetweenPerformances").asBoolean(false)));
        }
        return days;
    }

    private static List<Stretch> stretches(JsonNode node) {
        List<Stretch> parsed = new ArrayList<>();
        if (node == null || node.isNull()) {
            return parsed;
        }
        node.forEach(one -> parsed.add(stretch(one)));
        return parsed;
    }

    private static Stretch stretch(JsonNode pair) {
        return at(pair.get(0).asText(), pair.get(1).asText());
    }

    /** The tests run from {@code backend/}, and the examples are committed with the documentation. */
    private static Path examplesFile() {
        Path fromBackend = Path.of("..", "docs", "child-hours", "worked-example.json");
        return Files.exists(fromBackend) ? fromBackend : Path.of("docs", "child-hours", "worked-example.json");
    }
}
