package com.cinescout.logistics.fatigue;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * How much rest the schedule actually leaves between one day's wrap and the next day's call.
 *
 * <p>This is the most documented safety problem in the industry and the one a scheduling tool is
 * best placed to see. The hours are on the call sheet before anybody works them, so a schedule that
 * cannot be worked safely is visible weeks ahead and is usually noticed on the night.
 *
 * <p>Collective agreements set turnaround between ten and twelve hours and the figure is routinely
 * shorter in practice. The part this is really for is what those agreements leave out: the clock
 * starts at wrap and stops at call, so the drive home and the drive back are rest on paper. A
 * ten-hour turnaround with ninety minutes of driving at each end is seven hours at home, before
 * anybody has eaten or washed. CineScout already knows where the unit is and how far it is from
 * where it was, so it can take the travel off rather than leaving it in.
 *
 * <p><b>What this deliberately does not do.</b> It does not score anybody's fatigue. Research
 * relating sleep loss to impairment exists, and turning a schedule into a number on that scale
 * would be dressing a guess in somebody else's evidence. What it reports is hours, against
 * thresholds it names the source of, and one pattern: consecutive long days, which is what the
 * deaths the campaigns are named after had in common rather than any single shift.
 *
 * <p>Pure: no Spring, no database, no network.
 */
public final class Turnaround {

    private Turnaround() {
    }

    /** The shorter end of what collective agreements provide, and the figure breaches are counted against. */
    public static final Duration AGREEMENT_FLOOR = Duration.ofHours(10);

    /** The longer end, and the figure the "twelve on, twelve off" proposal asks for. */
    public static final Duration TWELVE_OFF = Duration.ofHours(12);

    /** A day longer than this is what the campaign started after Brent Hershman's death asked to cap. */
    public static final Duration LONG_DAY = Duration.ofHours(14);

    /** "Twelve on": the shift length the proposal asks for, shorter than the fourteen-hour cap. */
    public static final Duration TWELVE_ON = Duration.ofHours(12);

    /** Days this long in a row are the pattern, rather than any single shift. */
    public static final Duration WEARING_DAY = Duration.ofHours(13);

    /** How many in a row before the run itself is worth flagging. */
    public static final int RUN_THAT_TELLS = 3;

    /**
     * One shoot day as the call sheet has it.
     *
     * @param date      the day it starts
     * @param call      when the crew is called
     * @param wrap      when it wraps; at or before the call it is the next morning, which is how a
     *                  night shoot and the Friday that runs into Saturday both arrive
     * @param venue     where, for the report
     * @param moveInMinutes how long the unit move from the previous day's venue to this one takes,
     *                  or null when it is not known — then it is left out rather than guessed. It is
     *                  counted once, not twice: a move is travelled to get here, not there and back.
     */
    public record Day(LocalDate date, LocalTime call, LocalTime wrap, String venue, Integer moveInMinutes) {

        /** When the crew is called, as a moment. */
        public LocalDateTime calledAt() {
            return LocalDateTime.of(date, call);
        }

        /**
         * When it wraps, as a moment. A wrap at or before the call is the next morning: an eight in
         * the evening call wrapping at six is a night shoot, not a minus-fourteen-hour day.
         */
        public LocalDateTime wrappedAt() {
            LocalDateTime wrapped = LocalDateTime.of(date, wrap);
            return wrap.isAfter(call) ? wrapped : wrapped.plusDays(1);
        }

        public Duration worked() {
            return Duration.between(calledAt(), wrappedAt());
        }
    }

    /**
     * The rest between two days, on paper and after travel.
     *
     * @param from          the day that wrapped
     * @param to            the day being called
     * @param onPaper       wrap to call, which is what an agreement measures
     * @param afterTravel   the same less the unit move into the next day, or null when that is not
     *                      known. Still an upper bound: a commute at each end is on top and unknown
     * @param travelTaken   how much was taken off, for showing the working
     * @param breachesFloor true when the paper figure is under the ten hours agreements provide
     * @param underTwelve   true when the paper figure is under twelve
     * @param travelBreaks  true when the paper figure clears ten but the figure after the move does not
     */
    public record Rest(LocalDate from, LocalDate to, Duration onPaper, Duration afterTravel,
                       Duration travelTaken, boolean breachesFloor, boolean underTwelve, boolean travelBreaks) {
    }

    /**
     * A run of long days, which is the pattern rather than any single shift.
     *
     * @param from   the first day of the run
     * @param to     the last
     * @param days   how many
     * @param longest the longest day in it
     */
    public record Run(LocalDate from, LocalDate to, int days, Duration longest) {
    }

    /**
     * @param days          every shoot day with its length, longest first
     * @param rests         every gap between consecutive shoot days, shortest first
     * @param runs          every run of consecutive long days
     * @param overTwelve    how many days are longer than twelve hours
     * @param overFourteen  how many are longer than fourteen
     * @param breaches      how many turnarounds are under ten hours on paper
     * @param travelBreaks  how many clear ten on paper but not once the driving is counted
     * @param travelKnown   whether any travel time was known at all
     */
    public record Report(List<Worked> days, List<Rest> rests, List<Run> runs,
                         int overTwelve, int overFourteen, int breaches, int travelBreaks,
                         boolean travelKnown, String summary, String limitation) {
    }

    /** One day's length, for the report. */
    public record Worked(LocalDate date, String venue, LocalTime call, LocalTime wrap, Duration worked,
                         boolean overnight, boolean overTwelve, boolean overFourteen) {
    }

    public static final String LIMITATION =
            "These are the hours the call sheet plans, not the hours anybody works: prep before the call and "
                    + "wrap after it are on top, and the industry surveys put that at one to two hours a day. "
                    + "Nothing here scores fatigue, because turning a schedule into a number on a sleep-research "
                    + "scale would be dressing a guess in somebody else's evidence. The thresholds are the ones "
                    + "collective agreements and the twelve-on-twelve-off proposal state, and your own agreement "
                    + "may differ. The travel taken off is the unit move between one day's venue and the "
                    + "next; the journey between the base and wherever people sleep is on top of that and is "
                    + "not known here, so every figure is the most rest available rather than the rest taken.";

    /**
     * Reads a schedule for how much rest it leaves.
     *
     * @param days shoot days in any order; days with no call or wrap are skipped rather than guessed at
     */
    public static Report read(List<Day> days) {
        List<Day> ordered = days.stream()
                .filter(day -> day.call() != null && day.wrap() != null && day.date() != null)
                .sorted(Comparator.comparing(Day::date))
                .toList();

        List<Worked> worked = new ArrayList<>();
        for (Day day : ordered) {
            Duration length = day.worked();
            worked.add(new Worked(day.date(), day.venue(), day.call(), day.wrap(), length,
                    !day.wrap().isAfter(day.call()),
                    length.compareTo(TWELVE_ON) > 0, length.compareTo(LONG_DAY) > 0));
        }

        List<Rest> rests = new ArrayList<>();
        for (int i = 1; i < ordered.size(); i++) {
            rests.add(rest(ordered.get(i - 1), ordered.get(i)));
        }

        List<Run> runs = runsOfLongDays(ordered);

        int overTwelve = (int) worked.stream().filter(Worked::overTwelve).count();
        int overFourteen = (int) worked.stream().filter(Worked::overFourteen).count();
        int breaches = (int) rests.stream().filter(Rest::breachesFloor).count();
        int travelBreaks = (int) rests.stream().filter(Rest::travelBreaks).count();
        boolean travelKnown = ordered.stream().anyMatch(day -> day.moveInMinutes() != null);

        List<Worked> byLength = new ArrayList<>(worked);
        byLength.sort(Comparator.comparing(Worked::worked).reversed());
        List<Rest> byRest = new ArrayList<>(rests);
        byRest.sort(Comparator.comparing(Rest::onPaper));

        return new Report(List.copyOf(byLength), List.copyOf(byRest), runs,
                overTwelve, overFourteen, breaches, travelBreaks, travelKnown,
                summary(byLength, byRest, runs, breaches, travelBreaks, overFourteen), LIMITATION);
    }

    /** The gap between one day's wrap and the next day's call, on paper and after the unit move. */
    public static Rest rest(Day from, Day to) {
        Duration onPaper = Duration.between(from.wrappedAt(), to.calledAt());
        // The move is counted once. It is travelled to get to the next day's base, not there and
        // back, and doubling it would overstate the trouble on exactly the days that have least.
        Integer move = to.moveInMinutes();
        Duration travel = move == null ? null : Duration.ofMinutes(move);
        Duration afterTravel = travel == null ? null : onPaper.minus(travel);

        boolean breachesFloor = onPaper.compareTo(AGREEMENT_FLOOR) < 0;
        boolean travelBreaks = !breachesFloor && afterTravel != null && afterTravel.compareTo(AGREEMENT_FLOOR) < 0;
        return new Rest(from.date(), to.date(), onPaper, afterTravel, travel,
                breachesFloor, onPaper.compareTo(TWELVE_OFF) < 0, travelBreaks);
    }

    /**
     * Runs of consecutive calendar days each longer than {@link #WEARING_DAY}.
     *
     * <p>Consecutive by date: a day off breaks the run, which is the whole point of a day off. The
     * pattern matters more than any single shift, because the deaths these campaigns are named
     * after followed several long days rather than one.
     */
    static List<Run> runsOfLongDays(List<Day> ordered) {
        List<Run> runs = new ArrayList<>();
        int start = -1;
        Duration longest = Duration.ZERO;
        for (int i = 0; i < ordered.size(); i++) {
            Day day = ordered.get(i);
            boolean wearing = day.worked().compareTo(WEARING_DAY) > 0;
            boolean follows = start >= 0
                    && ChronoUnit.DAYS.between(ordered.get(i - 1).date(), day.date()) == 1;
            if (wearing && (start < 0 || follows)) {
                if (start < 0) {
                    start = i;
                    longest = day.worked();
                } else {
                    longest = day.worked().compareTo(longest) > 0 ? day.worked() : longest;
                }
                continue;
            }
            if (start >= 0) {
                close(runs, ordered, start, i - 1, longest);
                start = -1;
            }
            if (wearing) {
                start = i;
                longest = day.worked();
            }
        }
        if (start >= 0) {
            close(runs, ordered, start, ordered.size() - 1, longest);
        }
        return List.copyOf(runs);
    }

    private static void close(List<Run> runs, List<Day> ordered, int start, int end, Duration longest) {
        int length = end - start + 1;
        if (length >= RUN_THAT_TELLS) {
            runs.add(new Run(ordered.get(start).date(), ordered.get(end).date(), length, longest));
        }
    }

    private static String summary(List<Worked> byLength, List<Rest> byRest, List<Run> runs,
                                  int breaches, int travelBreaks, int overFourteen) {
        if (byLength.isEmpty()) {
            return "No shoot day has both a call and a wrap time yet, so there is nothing to measure.";
        }
        List<String> trouble = new ArrayList<>();
        if (breaches > 0) {
            Rest worst = byRest.get(0);
            trouble.add(breaches + (breaches == 1 ? " turnaround" : " turnarounds")
                    + " under the ten hours agreements provide, the shortest being "
                    + plain(worst.onPaper()) + " before " + worst.to());
        }
        if (travelBreaks > 0) {
            // "more" only reads right when something came before it.
            String more = breaches > 0 ? " more" : "";
            trouble.add(travelBreaks + more + (travelBreaks == 1 ? " turnaround that clears" : " turnarounds that clear")
                    + " ten hours on paper and not once the unit move into the next day is counted");
        }
        if (overFourteen > 0) {
            trouble.add(overFourteen + (overFourteen == 1 ? " day" : " days")
                    + " past fourteen hours, the longest being " + plain(byLength.get(0).worked()));
        }
        if (!runs.isEmpty()) {
            Run worst = runs.stream().max(Comparator.comparingInt(Run::days)).orElseThrow();
            trouble.add(worst.days() + " long days in a row from " + worst.from());
        }
        if (trouble.isEmpty()) {
            return "Every day is inside twelve hours and every turnaround clears ten, the unit moves included.";
        }
        return "This schedule asks for " + String.join("; ", trouble) + ".";
    }

    /** Hours and minutes, the way a call sheet reads. */
    public static String plain(Duration duration) {
        long minutes = duration.toMinutes();
        String sign = minutes < 0 ? "-" : "";
        minutes = Math.abs(minutes);
        long hours = minutes / 60;
        long rest = minutes % 60;
        if (hours == 0) {
            return sign + rest + " min";
        }
        return rest == 0 ? sign + hours + "h" : sign + hours + "h " + rest + "m";
    }
}
