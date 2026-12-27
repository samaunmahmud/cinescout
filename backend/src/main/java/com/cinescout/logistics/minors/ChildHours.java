package com.cinescout.logistics.minors;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.Month;
import java.time.Period;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Whether a shoot day is one a child is allowed to work, under the Children (Performances and
 * Activities) (England) Regulations 2014.
 *
 * <p>A child on a call sheet is not a scheduling detail. The hours are set in law, the licence
 * comes from the child's home local authority, and the authority may refuse the licence outright
 * if the application lands fewer than twenty-one days before the first performance (reg 4(2)).
 * That deadline is the part productions lose days to: by the time a schedule is firm enough to
 * apply against, the three weeks are often already gone. The limits themselves are tight enough
 * that an ordinary adult shoot day is illegal for a nine-year-old twice over — a ten-hour day is
 * past the nine and a half hours a child of that age may even be <em>present</em> for, before
 * anybody has filmed anything.
 *
 * <p>CineScout already holds the call and wrap times and which parts are in which scene, so it can
 * say weeks ahead which days break which regulation, rather than leaving it to be found when the
 * licence is refused.
 *
 * <p><b>Scope.</b> England only. Wales, Scotland and Northern Ireland license child performances
 * under their own instruments with different numbers, and guessing at them would be worse than
 * saying nothing. {@link #check} is told the date of birth and the plan; it does not know where the
 * child lives, so the caller is responsible for only asking about England.
 *
 * <p><b>What this is not.</b> It is not a licence, and it is not legal advice. It reports what the
 * regulations say about a plan. Every finding names the regulation it comes from so a production
 * co-ordinator can check it, and findings the regulations do not themselves require — the
 * Department for Education's longer overnight rest, for one — are reported as advisory and marked
 * as such rather than being presented as law.
 *
 * <p>Pure: no Spring, no database, no network.
 *
 * @see <a href="https://www.legislation.gov.uk/uksi/2014/3309/body/made">SI 2014/3309</a>
 */
public final class ChildHours {

    private ChildHours() {
    }

    // ---------------------------------------------------------------- bands

    /**
     * The three age bands the regulations work in. Reg 22(1) Table 2 splits at five and at nine;
     * reg 21(1) Table 1 splits only at five, so the two older bands share their earliest and latest
     * times.
     */
    public enum Band {

        /** Birth until the child reaches five. */
        UNDER_FIVE("under 5"),

        /** Five until the child reaches nine. */
        FIVE_TO_EIGHT("5 to 8"),

        /** Nine until school leaving age. */
        NINE_AND_OVER("9 and over");

        private final String label;

        Band(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /**
     * The numbers for one band, in minutes and clock times.
     *
     * @param maxPresentMinutes    reg 22(1): the longest the child may be at the place of
     *                             performance or rehearsal in a day
     * @param maxPerformingMinutes reg 22(1): of that, the longest actually performing or rehearsing
     * @param maxContinuousMinutes reg 22(1): the longest stretch of performing without a break
     * @param earliest             reg 21(1): not to be present before this
     * @param latest               reg 21(1): not to be present after this
     */
    public record Limits(int maxPresentMinutes, int maxPerformingMinutes, int maxContinuousMinutes,
                         LocalTime earliest, LocalTime latest) {
    }

    private static final Limits UNDER_FIVE_LIMITS =
            new Limits(5 * 60, 2 * 60, 30, LocalTime.of(7, 0), LocalTime.of(22, 0));
    private static final Limits FIVE_TO_EIGHT_LIMITS =
            new Limits(8 * 60, 3 * 60, 150, LocalTime.of(7, 0), LocalTime.of(23, 0));
    private static final Limits NINE_AND_OVER_LIMITS =
            new Limits(570, 5 * 60, 150, LocalTime.of(7, 0), LocalTime.of(23, 0));

    /** Reg 24: the shortest overnight break the regulations allow between days. */
    public static final int OVERNIGHT_MINIMUM_MINUTES = 12 * 60;

    /**
     * What the Department for Education's departmental advice expects instead, which a licensing
     * authority may impose as a condition. Advisory here, not a breach.
     */
    public static final int OVERNIGHT_EXPECTED_MINUTES = 14 * 60;

    /** Reg 26: the longest run of days in a row the child may perform or rehearse. */
    public static final int MAX_CONSECUTIVE_DAYS = 6;

    /** Reg 23(4): the gap between two performances on the same day. */
    public static final int BETWEEN_PERFORMANCES_MINUTES = 90;

    /** Reg 23(5): what that gap may be cut to where the earlier performance was under an hour. */
    public static final int BETWEEN_PERFORMANCES_RELIEVED_MINUTES = 45;

    /** Reg 4(2): how far ahead the licence application must reach the authority. */
    public static final int LICENCE_NOTICE_DAYS = 21;

    /** Reg 15(3)(a): the most children one chaperone may have charge of at a time. */
    public static final int MAX_CHILDREN_PER_CHAPERONE = 12;

    /**
     * Section 37(3)(a) of the Children and Young Persons Act 1963: a performance needs no licence
     * where nobody is paid and the child has performed on no more than this many days in the
     * preceding six months. The fourth day needs one.
     */
    public static final int UNLICENSED_DAYS_IN_SIX_MONTHS = 3;

    /** Reg 13(3)(e): tuition required on a day the child would otherwise be at school. */
    public static final int TUITION_PER_SCHOOL_DAY_MINUTES = 3 * 60;

    /** Reg 13(4): the most tuition that counts towards the requirement on any one day. */
    public static final int TUITION_DAILY_CAP_MINUTES = 5 * 60;

    /** Reg 13(4): the weekly aggregate, where tuition is averaged over a block of up to four weeks. */
    public static final int TUITION_PER_WEEK_MINUTES = 6 * 60;

    /** Reg 13(5): a period of tuition shorter than this does not count towards the requirement. */
    public static final int TUITION_MINIMUM_PERIOD_MINUTES = 30;

    /** Which band a child born on {@code dateOfBirth} falls in on {@code on}. */
    public static Band band(LocalDate dateOfBirth, LocalDate on) {
        int years = Period.between(dateOfBirth, on).getYears();
        if (years < 5) {
            return Band.UNDER_FIVE;
        }
        return years < 9 ? Band.FIVE_TO_EIGHT : Band.NINE_AND_OVER;
    }

    /** The numbers for the band a child of this age is in. */
    public static Limits limits(Band band) {
        return switch (band) {
            case UNDER_FIVE -> UNDER_FIVE_LIMITS;
            case FIVE_TO_EIGHT -> FIVE_TO_EIGHT_LIMITS;
            case NINE_AND_OVER -> NINE_AND_OVER_LIMITS;
        };
    }

    /**
     * The date the child stops being of compulsory school age, after which these regulations no
     * longer apply to them.
     *
     * <p>Section 8(3) of the Education Act 1996 with the Education (School Leaving Date) Act 1976:
     * there is one leaving date a year, the last Friday in June. A child leaves on the last Friday
     * in June of the school year in which they turn sixteen — a school year running from the first
     * of September. So a child turning sixteen in October 2026 is in the school year that began in
     * September 2026 and leaves in June 2027; one turning sixteen in July 2027 is still in that
     * same school year and leaves on the same day, a fortnight before their birthday.
     */
    public static LocalDate schoolLeavingDate(LocalDate dateOfBirth) {
        LocalDate sixteenth = dateOfBirth.plusYears(16);
        // The school year that contains the sixteenth birthday began on 1 September of either that
        // calendar year or the one before it.
        int yearBegins = sixteenth.getMonthValue() >= Month.SEPTEMBER.getValue()
                ? sixteenth.getYear()
                : sixteenth.getYear() - 1;
        return LocalDate.of(yearBegins + 1, Month.JUNE, 1)
                .with(TemporalAdjusters.lastInMonth(DayOfWeek.FRIDAY));
    }

    /** Whether these regulations still apply to the child on this date. */
    public static boolean ofCompulsorySchoolAge(LocalDate dateOfBirth, LocalDate on) {
        return !on.isAfter(schoolLeavingDate(dateOfBirth));
    }

    // ----------------------------------------------------------- the plan in

    /**
     * A stretch of clock time within one day.
     *
     * <p>{@code to} at or before {@code from} runs past midnight, which is how a late wrap arrives.
     */
    public record Stretch(LocalTime from, LocalTime to) {

        public Stretch {
            if (from == null || to == null) {
                throw new IllegalArgumentException("a stretch needs both ends");
            }
        }

        /** How long it lasts, taking a wrap past midnight as the next morning. */
        public int minutes() {
            int span = (int) ChronoUnit.MINUTES.between(from, to);
            return span > 0 ? span : span + 24 * 60;
        }

        LocalDateTime startsOn(LocalDate date) {
            return LocalDateTime.of(date, from);
        }

        LocalDateTime endsOn(LocalDate date) {
            return startsOn(date).plusMinutes(minutes());
        }
    }

    /**
     * One day as the call sheet has it, for one child.
     *
     * @param date      the day it starts
     * @param present   from when the child arrives at the place of performance or rehearsal to when
     *                  they leave. Reg 21(2) excludes the child's own home and their school, so
     *                  this is the unit base or the venue, not the car
     * @param performing the stretches actually performing or rehearsing, within {@code present}.
     *                  On a film unit these are takes and rehearsal within one engagement, so the
     *                  gaps between them are ordinary waiting rather than the gap between two
     *                  performances; see {@code separatePerformances}
     * @param breaks    the breaks given, within {@code present}
     * @param schoolDay whether this is a day the child would otherwise have been required to be at
     *                  school, which is what makes tuition due under reg 13(3)(e)
     * @param tuitionPeriodsMinutes the periods of education given, each as its own entry: reg 13(5)
     *                  throws away any period under thirty minutes, so two twenty-minute periods
     *                  are nothing at all rather than forty minutes
     * @param separatePerformances whether the stretches in {@code performing} are distinct
     *                  performances — a matinee and an evening show — rather than takes and
     *                  rehearsal within one engagement. Reg 23(4)'s hour and a half applies between
     *                  performances, not between takes, so on a film unit this is almost always
     *                  false and setting it true would invent breaches out of ordinary waiting
     * @param sameVenueBetweenPerformances whether the second performance of the day needs no travel
     *                  from the first, which is one of the two conditions reg 23(5) puts on cutting
     *                  the gap between performances to forty-five minutes. Only read when
     *                  {@code separatePerformances} is true
     */
    public record Day(LocalDate date, Stretch present, List<Stretch> performing, List<Stretch> breaks,
                      boolean schoolDay, List<Integer> tuitionPeriodsMinutes,
                      boolean separatePerformances, boolean sameVenueBetweenPerformances) {

        public Day {
            if (date == null || present == null) {
                throw new IllegalArgumentException("a day needs a date and the hours present");
            }
            performing = performing == null ? List.of() : List.copyOf(performing);
            breaks = breaks == null ? List.of() : List.copyOf(breaks);
            tuitionPeriodsMinutes = tuitionPeriodsMinutes == null ? List.of() : List.copyOf(tuitionPeriodsMinutes);
        }

        /**
         * A day on a film unit: one engagement, however many takes it holds, so reg 23(4) does not
         * come into it. This is the constructor a call sheet maps onto.
         */
        public static Day onSet(LocalDate date, Stretch present, List<Stretch> performing,
                                List<Stretch> breaks, boolean schoolDay, List<Integer> tuitionPeriodsMinutes) {
            return new Day(date, present, performing, breaks, schoolDay, tuitionPeriodsMinutes, false, false);
        }

        /** Reg 13(5): only periods of thirty minutes or more count towards the tuition due. */
        public int countingTuitionMinutes() {
            int total = 0;
            for (int period : tuitionPeriodsMinutes) {
                if (period >= TUITION_MINIMUM_PERIOD_MINUTES) {
                    total += period;
                }
            }
            return Math.min(total, TUITION_DAILY_CAP_MINUTES);
        }

        /**
         * How long the child is at the place, for reg 22(1).
         *
         * <p>Reg 22(2) puts education under reg 13 into this figure even when it is given somewhere
         * else, so tuition given away from the place still eats into the hours. Only tuition
         * outside the hours present is added: tuition at the unit base is already inside them.
         */
        public int presentMinutes() {
            int atThePlace = present.minutes();
            int tuition = countingTuitionMinutes();
            int tuitionWithin = Math.min(tuition, atThePlace);
            return atThePlace + (tuition - tuitionWithin);
        }

        public int performingMinutes() {
            int total = 0;
            for (Stretch stretch : performing) {
                total += stretch.minutes();
            }
            return total;
        }
    }

    // ---------------------------------------------------------- the findings

    /** Whether a finding is the regulations speaking or somebody's guidance. */
    public enum Severity {

        /** The plan breaks the regulations as made. */
        BREACH,

        /**
         * The plan is within the regulations but outside what the Department for Education's advice
         * expects, or outside what a licensing authority commonly imposes as a condition. Worth
         * seeing; not unlawful.
         */
        ADVISORY
    }

    /**
     * One thing wrong with the plan.
     *
     * @param severity   whether it is the regulations or guidance
     * @param date       the day it is about, or null where it is about the licence rather than a day
     * @param regulation where it comes from, written as somebody would cite it
     * @param message    what is wrong, in the production's own terms
     */
    public record Finding(Severity severity, LocalDate date, String regulation, String message) {
    }

    /**
     * What the plan looks like against the regulations.
     *
     * @param band            the band the child was in on the first day checked
     * @param limits          the numbers that band is held to, so a caller can show them
     * @param findings        everything wrong, worst day first
     * @param licensable      whether a licence is needed at all, or the four-day rule covers it
     * @param daysChecked     how many days were looked at
     */
    public record Report(Band band, Limits limits, List<Finding> findings, boolean licensable, int daysChecked) {

        public Report {
            findings = findings == null ? List.of() : List.copyOf(findings);
        }

        public boolean clear() {
            return findings.stream().noneMatch(f -> f.severity() == Severity.BREACH);
        }

        public List<Finding> breaches() {
            return findings.stream().filter(f -> f.severity() == Severity.BREACH).toList();
        }

        public List<Finding> advisories() {
            return findings.stream().filter(f -> f.severity() == Severity.ADVISORY).toList();
        }
    }

    /**
     * What the production knows about the licence, which is about the child rather than any one day.
     *
     * @param applicationSentOn    when the application went to the authority, or null if it has not
     * @param paid                 whether the child or anybody on their behalf is paid more than
     *                             out-of-pocket expenses, which rules out the four-day exemption
     * @param performanceDaysInLastSixMonths how many days the child has already performed on in the
     *                             six months before the first day here, for the four-day rule
     * @param missesSchool         whether taking part means missing school, which also rules the
     *                             exemption out
     * @param childrenPerChaperone how many children the chaperone on this unit has charge of
     */
    public record Licence(LocalDate applicationSentOn, boolean paid, int performanceDaysInLastSixMonths,
                          boolean missesSchool, int childrenPerChaperone) {

        /** Nothing known yet: a licence will be needed and no application has gone in. */
        public static Licence unknown() {
            return new Licence(null, true, 0, true, 1);
        }
    }

    // ------------------------------------------------------------- the check

    /**
     * Read a child's days against the regulations.
     *
     * @param dateOfBirth the child's date of birth, which decides the band and whether the
     *                    regulations apply at all
     * @param days        the days they are on, in any order
     * @param licence     what is known about the licence
     * @return every breach and advisory the plan contains
     */
    public static Report check(LocalDate dateOfBirth, List<Day> days, Licence licence) {
        if (dateOfBirth == null) {
            throw new IllegalArgumentException("the band depends on the date of birth");
        }
        Licence about = licence == null ? Licence.unknown() : licence;
        List<Day> ordered = new ArrayList<>(days == null ? List.of() : days);
        ordered.sort(Comparator.comparing(Day::date));

        List<Finding> findings = new ArrayList<>();
        if (ordered.isEmpty()) {
            return new Report(band(dateOfBirth, LocalDate.now()), limits(band(dateOfBirth, LocalDate.now())),
                    findings, false, 0);
        }

        LocalDate first = ordered.getFirst().date();
        Band band = band(dateOfBirth, first);
        Limits limits = limits(band);

        // A child past school leaving age is not a child for these regulations, and reporting
        // breaches against them would be noise rather than care.
        if (!ofCompulsorySchoolAge(dateOfBirth, first)) {
            return new Report(band, limits, List.of(), false, ordered.size());
        }

        boolean licensable = licensable(about, ordered.size());
        checkLicence(findings, about, first, licensable);
        checkChaperone(findings, about, first);

        for (Day day : ordered) {
            // The band is read fresh each day: a child who turns nine mid-schedule gets the longer
            // hours from their birthday, and one who turns five stops being an under-five.
            Band onTheDay = band(dateOfBirth, day.date());
            Limits theirs = limits(onTheDay);
            checkTimes(findings, day, theirs);
            checkHours(findings, day, theirs);
            checkContinuous(findings, day, theirs);
            checkBreaks(findings, day, onTheDay);
            checkBetweenPerformances(findings, day);
            checkTuition(findings, day);
        }
        checkOvernight(findings, ordered);
        checkConsecutiveDays(findings, ordered);
        checkTuitionPerWeek(findings, ordered);

        findings.sort(Comparator
                .comparing((Finding f) -> f.severity() == Severity.BREACH ? 0 : 1)
                .thenComparing(f -> f.date() == null ? LocalDate.MIN : f.date()));
        return new Report(band, limits, findings, licensable, ordered.size());
    }

    /**
     * Whether a licence is needed at all.
     *
     * <p>Section 37(3)(a) of the 1963 Act lets a child perform unlicensed where nobody is paid and
     * they have performed on no more than three days in the preceding six months. Days already
     * performed and days in this plan both count towards the four.
     */
    private static boolean licensable(Licence licence, int daysInPlan) {
        if (licence.paid() || licence.missesSchool()) {
            return true;
        }
        return licence.performanceDaysInLastSixMonths() + daysInPlan > UNLICENSED_DAYS_IN_SIX_MONTHS;
    }

    private static void checkLicence(List<Finding> findings, Licence licence, LocalDate first, boolean licensable) {
        if (!licensable) {
            return;
        }
        if (licence.applicationSentOn() == null) {
            findings.add(new Finding(Severity.BREACH, null, "reg 4(2)",
                    "A licence is needed and no application has gone in. It must reach the child's home "
                            + "authority by " + first.minusDays(LICENCE_NOTICE_DAYS)
                            + ", twenty-one days before the first day."));
            return;
        }
        long notice = ChronoUnit.DAYS.between(licence.applicationSentOn(), first);
        if (notice < LICENCE_NOTICE_DAYS) {
            findings.add(new Finding(Severity.BREACH, null, "reg 4(2)",
                    "The licence application gives " + notice + " days' notice before the first day. The "
                            + "authority may refuse it outright under twenty-one."));
        }
    }

    private static void checkChaperone(List<Finding> findings, Licence licence, LocalDate first) {
        if (licence.childrenPerChaperone() > MAX_CHILDREN_PER_CHAPERONE) {
            findings.add(new Finding(Severity.BREACH, first, "reg 15(3)(a)",
                    "The chaperone has " + licence.childrenPerChaperone() + " children in their charge. "
                            + "Twelve is the most one chaperone may take."));
        }
    }

    private static void checkTimes(List<Finding> findings, Day day, Limits limits) {
        LocalTime arrive = day.present().from();
        if (arrive.isBefore(limits.earliest())) {
            findings.add(new Finding(Severity.BREACH, day.date(), "reg 21(1)",
                    "Called to the place at " + arrive + ". The child may not be there before "
                            + limits.earliest() + "."));
        }
        int endMinuteOfDay = toMinutes(day.present().from()) + day.present().minutes();
        int latest = toMinutes(limits.latest());
        if (endMinuteOfDay > latest) {
            findings.add(new Finding(Severity.BREACH, day.date(), "reg 21(1)",
                    "Still at the place at " + clock(endMinuteOfDay) + ". The child must have left by "
                            + limits.latest() + ", unless the authority has allowed night work under reg 28."));
        }
    }

    private static void checkHours(List<Finding> findings, Day day, Limits limits) {
        int present = day.presentMinutes();
        if (present > limits.maxPresentMinutes()) {
            findings.add(new Finding(Severity.BREACH, day.date(), "reg 22(1)",
                    "At the place for " + hours(present) + ". The most allowed is "
                            + hours(limits.maxPresentMinutes()) + ", and education counts towards it "
                            + "even when given elsewhere."));
        }
        int performing = day.performingMinutes();
        if (performing > limits.maxPerformingMinutes()) {
            findings.add(new Finding(Severity.BREACH, day.date(), "reg 22(1)",
                    "Performing or rehearsing for " + hours(performing) + ". The most allowed is "
                            + hours(limits.maxPerformingMinutes()) + "."));
        }
        if (performing > present) {
            findings.add(new Finding(Severity.BREACH, day.date(), "reg 22(1)",
                    "The day has " + hours(performing) + " of performing inside " + hours(present)
                            + " at the place, which cannot be right."));
        }
    }

    private static void checkContinuous(List<Finding> findings, Day day, Limits limits) {
        for (Stretch stretch : day.performing()) {
            if (stretch.minutes() > limits.maxContinuousMinutes()) {
                findings.add(new Finding(Severity.BREACH, day.date(), "reg 22(1)",
                        "A stretch of " + hours(stretch.minutes()) + " from " + stretch.from()
                                + " without a break. The most allowed in one go is "
                                + hours(limits.maxContinuousMinutes()) + "."));
            }
        }
    }

    /**
     * Reg 23. The break a day owes depends on how long the child is there, and the under-fives are
     * on a different rule from everybody else.
     */
    private static void checkBreaks(List<Finding> findings, Day day, Band band) {
        int present = day.presentMinutes();
        List<Integer> lengths = day.breaks().stream().map(Stretch::minutes).sorted(Comparator.reverseOrder()).toList();

        if (band == Band.UNDER_FIVE) {
            for (int length : lengths) {
                if (length < 15) {
                    findings.add(new Finding(Severity.BREACH, day.date(), "reg 23(1)(a)",
                            "A break of " + length + " minutes. Every break must be at least fifteen."));
                }
            }
            if (present >= 4 * 60 && (lengths.isEmpty() || lengths.getFirst() < 45)) {
                findings.add(new Finding(Severity.BREACH, day.date(), "reg 23(1)(a)",
                        "Four hours or more at the place and no break of forty-five minutes for a meal."));
            }
            return;
        }

        if (present <= 4 * 60) {
            return;
        }
        boolean meal = !lengths.isEmpty() && lengths.getFirst() >= 45;
        // The meal break is spent; the shorter breaks are what is left after it.
        List<Integer> others = meal ? lengths.subList(1, lengths.size()) : lengths;
        long shortBreaks = others.stream().filter(length -> length >= 15).count();
        int shortBreaksDue = present >= 8 * 60 ? 2 : 1;

        if (!meal) {
            findings.add(new Finding(Severity.BREACH, day.date(), "reg 23(2)",
                    "More than four hours at the place and no meal break of forty-five minutes."));
        }
        if (shortBreaks < shortBreaksDue) {
            String rule = present >= 8 * 60 ? "reg 23(3)" : "reg 23(2)";
            findings.add(new Finding(Severity.BREACH, day.date(), rule,
                    hours(present) + " at the place needs the meal break and " + shortBreaksDue
                            + (shortBreaksDue == 1 ? " further break" : " further breaks")
                            + " of fifteen minutes; the day has " + shortBreaks + "."));
        }
    }

    /**
     * Reg 23(4) and 23(5): the gap between one performance and the next on the same day.
     *
     * <p>Only where the day really does hold two performances. The hour and a half is not a rule
     * about the gaps between takes, and reading it that way would report a breach every time a
     * child waited half an hour between setups, which is most of a shoot day.
     */
    private static void checkBetweenPerformances(List<Finding> findings, Day day) {
        List<Stretch> ordered = day.performing().stream()
                .sorted(Comparator.comparing(Stretch::from)).toList();
        for (int i = 1; i < ordered.size(); i++) {
            Stretch before = ordered.get(i - 1);
            Stretch after = ordered.get(i);
            int gap = (int) ChronoUnit.MINUTES.between(
                    before.startsOn(day.date()).plusMinutes(before.minutes()), after.startsOn(day.date()));
            if (gap < 0) {
                findings.add(new Finding(Severity.BREACH, day.date(), "reg 22(1)",
                        "Two stretches of performing overlap, at " + before.from() + " and " + after.from()
                                + ", so the day's hours cannot be right."));
                continue;
            }
            if (!day.separatePerformances()) {
                continue;
            }
            boolean relieved = before.minutes() < 60 && day.sameVenueBetweenPerformances();
            int due = relieved ? BETWEEN_PERFORMANCES_RELIEVED_MINUTES : BETWEEN_PERFORMANCES_MINUTES;
            if (gap < due) {
                findings.add(new Finding(Severity.BREACH, day.date(), relieved ? "reg 23(5)" : "reg 23(4)",
                        "Only " + gap + " minutes between the performance at " + before.from() + " and the "
                                + "one at " + after.from() + ". " + (relieved
                                ? "Forty-five is the least, even where the first ran under an hour at the same place."
                                : "An hour and a half is due between performances.")));
            }
        }
    }

    /** Reg 24: twelve hours between leaving the place one day and arriving the next. */
    private static void checkOvernight(List<Finding> findings, List<Day> ordered) {
        for (int i = 1; i < ordered.size(); i++) {
            Day before = ordered.get(i - 1);
            Day after = ordered.get(i);
            LocalDateTime left = before.present().endsOn(before.date());
            LocalDateTime arrives = after.present().startsOn(after.date());
            int gap = (int) ChronoUnit.MINUTES.between(left, arrives);
            if (gap < 0) {
                continue;
            }
            if (gap < OVERNIGHT_MINIMUM_MINUTES) {
                findings.add(new Finding(Severity.BREACH, after.date(), "reg 24",
                        "Only " + hours(gap) + " between leaving on " + before.date() + " and the call on "
                                + after.date() + ". Twelve hours is the minimum overnight break."));
            } else if (gap < OVERNIGHT_EXPECTED_MINUTES) {
                findings.add(new Finding(Severity.ADVISORY, after.date(), "reg 24 (DfE advice)",
                        hours(gap) + " overnight before " + after.date()
                                + ". Within the regulations, but the Department for Education's advice expects "
                                + "fourteen and an authority may make that a condition of the licence."));
            }
        }
    }

    /** Reg 26: not more than six days in a row. */
    private static void checkConsecutiveDays(List<Finding> findings, List<Day> ordered) {
        int run = 1;
        for (int i = 1; i <= ordered.size(); i++) {
            boolean continues = i < ordered.size()
                    && ordered.get(i).date().equals(ordered.get(i - 1).date().plusDays(1));
            if (continues) {
                run++;
                continue;
            }
            if (run > MAX_CONSECUTIVE_DAYS) {
                LocalDate startsOn = ordered.get(i - run).date();
                findings.add(new Finding(Severity.BREACH, startsOn, "reg 26",
                        run + " days in a row from " + startsOn + ". Six is the most the child may work."));
            }
            run = 1;
        }
    }

    /** Reg 13(3)(e) and 13(4): the tuition a school day owes. */
    private static void checkTuition(List<Finding> findings, Day day) {
        if (!day.schoolDay()) {
            return;
        }
        for (int period : day.tuitionPeriodsMinutes()) {
            if (period > 0 && period < TUITION_MINIMUM_PERIOD_MINUTES) {
                findings.add(new Finding(Severity.ADVISORY, day.date(), "reg 13(5)",
                        "A period of " + period + " minutes' tuition does not count: anything under thirty "
                                + "minutes is disregarded."));
            }
        }
        int given = day.countingTuitionMinutes();
        if (given < TUITION_PER_SCHOOL_DAY_MINUTES) {
            findings.add(new Finding(Severity.BREACH, day.date(), "reg 13(3)(e)",
                    hours(given) + " of tuition on a school day. Three hours is due, unless the week is "
                            + "being aggregated over a block of up to four weeks."));
        }
    }

    /**
     * Reg 13(4): where the three hours a day are not given, a block of up to four weeks may be
     * aggregated instead, at six hours a week and no more than five hours counting on any one day.
     */
    private static void checkTuitionPerWeek(List<Finding> findings, List<Day> ordered) {
        List<Day> schoolDays = ordered.stream().filter(Day::schoolDay).toList();
        if (schoolDays.isEmpty()) {
            return;
        }
        LocalDate first = schoolDays.getFirst().date();
        int weeks = (int) (ChronoUnit.DAYS.between(first, schoolDays.getLast().date()) / 7) + 1;
        if (weeks > 4) {
            // Past four weeks the aggregation is not available and the daily rule stands on its own,
            // which checkTuition has already reported on.
            return;
        }
        int given = schoolDays.stream().mapToInt(Day::countingTuitionMinutes).sum();
        int due = weeks * TUITION_PER_WEEK_MINUTES;
        if (given < due) {
            findings.add(new Finding(Severity.ADVISORY, first, "reg 13(4)",
                    "Over " + weeks + (weeks == 1 ? " week" : " weeks") + " the schedule gives " + hours(given)
                            + " of tuition. Aggregating the block needs " + hours(due) + "."));
        }
    }

    // ------------------------------------------------------------- formatting

    private static int toMinutes(LocalTime time) {
        return time.getHour() * 60 + time.getMinute();
    }

    private static String clock(int minuteOfDay) {
        int wrapped = minuteOfDay % (24 * 60);
        return String.format("%02d:%02d", wrapped / 60, wrapped % 60);
    }

    /** Minutes as somebody would say them out loud, which is what a finding needs to read well. */
    static String hours(int minutes) {
        if (minutes < 60) {
            return minutes + (minutes == 1 ? " minute" : " minutes");
        }
        int whole = minutes / 60;
        int rest = minutes % 60;
        String head = whole + (whole == 1 ? " hour" : " hours");
        return rest == 0 ? head : head + " " + rest + (rest == 1 ? " minute" : " minutes");
    }
}
