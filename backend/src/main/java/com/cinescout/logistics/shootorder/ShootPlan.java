package com.cinescout.logistics.shootorder;

import com.cinescout.logistics.fatigue.Turnaround;
import com.cinescout.logistics.shootorder.ShootingProblem.Block;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Turns a schedule into the question {@link ShootOrder} answers, and the answer back into dates.
 *
 * <p>What is already on one day stays on one day: which scenes fit in a day is a judgement about pages, set-ups and
 * light that a script does not hold. So this moves whole days among the dates the shoot already has.
 *
 * <p>Pure: no Spring, no database, no clock.
 */
public final class ShootPlan {

    /** Longer shoots than this are turned away rather than searched badly. */
    public static final int MOST_DAYS = 60;

    private static final int MINUTES_A_DAY = 24 * 60;

    private ShootPlan() {
    }

    /**
     * A dated scene.
     *
     * @param venues where it is confirmed to shoot; one number for one place, however many scenes use it
     * @param wrap   at or before {@code call} it is the next morning; either may be null
     */
    public record SceneWork(UUID id, LocalDate start, LocalDate end, List<String> cast, List<Integer> venues, LocalTime call, LocalTime wrap) {
    }

    /** What one of the cast is paid a day, in pence or cents, and when they can work; null for what has not been said. */
    public record Terms(Long dayRate, LocalDate from, LocalDate until) {

        boolean allow(LocalDate date) {
            return (from == null || !date.isBefore(from)) && (until == null || !date.isAfter(until));
        }
    }

    /** @param booked true when the venue is held or booked for the production that day, false when it cannot be had */
    public record VenueDay(int venue, LocalDate date, boolean booked) {
    }

    /** @param keep days whose work the user does not want moved */
    public record Options(Set<LocalDate> keep, boolean venuesTogether, boolean payDaysOff) {
    }

    public enum Status {
        /** Proven: no allowed order costs less. */
        BEST,
        /** The best found on a shoot too long to be sure; the floor says how much better it could be. */
        FOUND,
        /** Proven: the rules leave no order at all, not even today's. */
        NO_ORDER,
        /** Too long to solve exactly, and today's order breaks a rule, so there was nothing to start from. */
        UNKNOWN,
        /** Too many days or cast. */
        TOO_BIG,
        /** Fewer than two shoot days. */
        NOTHING_TO_ORDER
    }

    public enum Rule { CAST_AWAY, VENUE_UNAVAILABLE, SHORT_REST, VENUE_SPLIT }

    /** A rule today's order breaks: on which day, and whose name or which venue it is about (null for rest). */
    public record Broken(Rule rule, LocalDate date, String who, Integer venue) {
    }

    public enum Fixed { KEPT, VENUE_BOOKED }

    /** @param takesFrom the day whose work the plan puts on this one; the day itself when nothing changes */
    public record Day(LocalDate date, List<UUID> scenes, List<String> cast, LocalDate takesFrom, Fixed fixed) {
    }

    /** @param mayWait whether any order could leave them waiting: they work on more than one day */
    public record Person(String name, Terms terms, int works, long waitsNow, long waitsThen, boolean mayWait) {
    }

    public record Move(UUID scene, LocalDate start, LocalDate end) {
    }

    /**
     * @param inMoney        true when the costs are in pence or cents; false when they are days of waiting, because a rate
     *                       is missing
     * @param costThen       null when there is no plan
     * @param floor          no allowed order costs less than this
     * @param costApart      what the best order would cost if venues could be left and come back to; null when not asked
     * @param withoutTimes   shoot days with no call or no wrap, whose rest could not be checked
     */
    public record Plan(Status status, boolean inMoney, long costNow, Long costThen, long floor, Long costApart, List<Broken> brokenNow,
                       List<Day> days, List<Person> cast, List<Move> moves, int withoutTimes) {
    }

    public static Plan plan(List<SceneWork> scenes, Map<String, Terms> terms, List<VenueDay> venueDays, Options options) {
        TreeMap<LocalDate, List<SceneWork>> byDate = byDate(scenes);
        if (byDate == null) {
            return empty(Status.TOO_BIG);
        }
        if (byDate.size() < 2) {
            return empty(Status.NOTHING_TO_ORDER);
        }
        return new Planner(byDate, terms, venueDays, options).plan();
    }

    private static Plan empty(Status status) {
        return new Plan(status, false, 0, null, 0, null, List.of(), List.of(), List.of(), List.of(), 0);
    }

    /** Null when there are more than {@value #MOST_DAYS} days, found without walking a mistyped decade-long scene. */
    private static TreeMap<LocalDate, List<SceneWork>> byDate(List<SceneWork> scenes) {
        TreeMap<LocalDate, List<SceneWork>> byDate = new TreeMap<>();
        for (SceneWork scene : scenes) {
            for (LocalDate date = scene.start(); !date.isAfter(scene.end()); date = date.plusDays(1)) {
                byDate.computeIfAbsent(date, day -> new ArrayList<>()).add(scene);
                if (byDate.size() > MOST_DAYS) {
                    return null;
                }
            }
        }
        return byDate;
    }

    /** One question's working: the shoot's dates in order, and the runs of them that must stay together. */
    private static final class Planner {

        private final TreeMap<LocalDate, List<SceneWork>> byDate;
        private final List<LocalDate> dates;
        private final Map<String, Terms> terms;
        private final Map<Integer, Set<LocalDate>> unavailable = new HashMap<>();
        private final Map<Integer, Set<LocalDate>> booked = new HashMap<>();
        private final Options options;
        /** For each block, its first and last day as indexes into {@code dates}. */
        private final List<int[]> runs = new ArrayList<>();

        Planner(TreeMap<LocalDate, List<SceneWork>> byDate, Map<String, Terms> terms, List<VenueDay> venueDays, Options options) {
            this.byDate = byDate;
            this.dates = List.copyOf(byDate.keySet());
            this.terms = terms;
            this.options = options;
            for (VenueDay day : venueDays) {
                (day.booked() ? booked : unavailable).computeIfAbsent(day.venue(), venue -> new LinkedHashSet<>()).add(day.date());
            }
            // A scene shot over several days ties them together, along with whatever else is on them.
            for (int day = 0; day < dates.size(); day++) {
                LocalDate date = dates.get(day);
                boolean tied = day > 0 && work(day).stream().anyMatch(scene -> scene.start().isBefore(date));
                if (tied) {
                    runs.getLast()[1] = day;
                } else {
                    runs.add(new int[] {day, day});
                }
            }
        }

        private List<SceneWork> work(int day) {
            return byDate.get(dates.get(day));
        }

        private Set<String> cast(int day) {
            Set<String> names = new LinkedHashSet<>();
            work(day).forEach(scene -> names.addAll(scene.cast()));
            return names;
        }

        private Set<Integer> venues(int day) {
            Set<Integer> venues = new LinkedHashSet<>();
            work(day).forEach(scene -> venues.addAll(scene.venues()));
            return venues;
        }

        Plan plan() {
            Map<String, Integer> works = new LinkedHashMap<>();
            for (int day = 0; day < dates.size(); day++) {
                cast(day).forEach(name -> works.merge(name, 1, Integer::sum));
            }
            // Somebody with one day can never be kept waiting, so they need neither a rate nor a place in the sums.
            List<String> waiters = works.keySet().stream().filter(name -> works.get(name) > 1).toList();
            if (waiters.size() > ShootingProblem.MOST_CAST) {
                return empty(Status.TOO_BIG);
            }
            boolean inMoney = !waiters.isEmpty() && waiters.stream().allMatch(name -> terms.get(name) != null && terms.get(name).dayRate() != null);
            long[] rates = waiters.stream().mapToLong(name -> inMoney ? terms.get(name).dayRate() : 1).toArray();

            ShootingProblem problem = problem(rates, waiters, options.venuesTogether());
            int[] now = new int[runs.size()];
            Arrays.setAll(now, i -> i);
            ShootOrder.Result result = ShootOrder.solve(problem);
            Long apart = null;
            if (options.venuesTogether() && result.proven()) {
                ShootOrder.Result freed = ShootOrder.solve(problem(rates, waiters, false));
                apart = freed.order() == null ? null : freed.cost();
            }

            int[] then = result.order();
            Status status = then != null ? (result.proven() ? Status.BEST : Status.FOUND)
                    : result.proven() ? Status.NO_ORDER : Status.UNKNOWN;
            int[] takesFrom = then == null ? daysInOrder(now) : daysInOrder(then);

            List<Day> days = new ArrayList<>();
            for (int day = 0; day < dates.size(); day++) {
                days.add(new Day(dates.get(day), work(day).stream().map(SceneWork::id).toList(), List.copyOf(cast(day)),
                        dates.get(takesFrom[day]), fixed(day)));
            }
            List<Person> people = works.keySet().stream().map(name -> new Person(name, terms.get(name), works.get(name),
                    waits(name, daysInOrder(now)), waits(name, takesFrom), works.get(name) > 1)).toList();
            int withoutTimes = (int) byDate.values().stream().filter(work -> hours(work) == null).count();
            return new Plan(status, inMoney, ShootOrder.cost(problem, now), then == null ? null : result.cost(), result.floor(), apart,
                    brokenNow(problem, now), days, people, moves(takesFrom), withoutTimes);
        }

        private ShootingProblem problem(long[] rates, List<String> waiters, boolean venuesTogether) {
            List<Block> blocks = new ArrayList<>();
            for (int[] run : runs) {
                long[] cast = new long[run[1] - run[0] + 1];
                for (int day = run[0]; day <= run[1]; day++) {
                    for (String name : cast(day)) {
                        int who = waiters.indexOf(name);
                        cast[day - run[0]] |= who < 0 ? 0 : 1L << who;
                    }
                }
                boolean[] mayStart = new boolean[dates.size()];
                for (int at = 0; at < dates.size(); at++) {
                    mayStart[at] = mayStart(run, at);
                }
                blocks.add(new Block(cast, venueOf(run), run[0], mayStart));
            }
            int[] daysOff = new int[dates.size() - 1];
            for (int day = 0; day < daysOff.length; day++) {
                daysOff[day] = (int) ChronoUnit.DAYS.between(dates.get(day), dates.get(day + 1)) - 1;
            }
            boolean[][] tooClose = new boolean[runs.size()][runs.size()];
            for (int a = 0; a < runs.size(); a++) {
                for (int b = 0; b < runs.size(); b++) {
                    tooClose[a][b] = a != b && tooClose(runs.get(a)[1], runs.get(b)[0]);
                }
            }
            return new ShootingProblem(rates, blocks, daysOff, tooClose, venuesTogether, options.payDaysOff());
        }

        private boolean mayStart(int[] run, int at) {
            int length = run[1] - run[0];
            // Days that belong together need dates in a row, with no day off in the middle of a scene.
            if (at + length >= dates.size() || ChronoUnit.DAYS.between(dates.get(at), dates.get(at + length)) != length) {
                return false;
            }
            for (int day = run[0]; day <= run[1]; day++) {
                if (at != run[0] && fixed(day) != null) {
                    return false;
                }
                LocalDate date = dates.get(at + day - run[0]);
                if (cast(day).stream().anyMatch(name -> away(name, date)) || venues(day).stream().anyMatch(venue -> shut(venue, date))) {
                    return false;
                }
            }
            return true;
        }

        private boolean away(String name, LocalDate date) {
            return terms.containsKey(name) && !terms.get(name).allow(date);
        }

        private boolean shut(int venue, LocalDate date) {
            return unavailable.getOrDefault(venue, Set.of()).contains(date);
        }

        private Fixed fixed(int day) {
            LocalDate date = dates.get(day);
            if (venues(day).stream().anyMatch(venue -> booked.getOrDefault(venue, Set.of()).contains(date))) {
                return Fixed.VENUE_BOOKED;
            }
            return options.keep().contains(date) ? Fixed.KEPT : null;
        }

        /** The first venue of the first scene that has one; a day at two places counts as the first of them. */
        private int venueOf(int[] run) {
            for (int day = run[0]; day <= run[1]; day++) {
                for (int venue : venues(day)) {
                    return venue;
                }
            }
            return -1;
        }

        /** Whether {@code next}, on the day straight after {@code day}, is called before ten hours have passed since the wrap. */
        private boolean tooClose(int day, int next) {
            int[] before = hours(work(day));
            int[] after = hours(work(next));
            return before != null && after != null
                    && after[0] + MINUTES_A_DAY - before[1] < Turnaround.AGREEMENT_FLOOR.toMinutes();
        }

        /** The day's first call and last wrap in minutes from midnight, a wrap past midnight running over 24 hours; null when unknown. */
        private static int[] hours(List<SceneWork> work) {
            int call = Integer.MAX_VALUE;
            int wrap = Integer.MIN_VALUE;
            for (SceneWork scene : work) {
                if (scene.call() == null || scene.wrap() == null) {
                    continue;
                }
                int from = scene.call().toSecondOfDay() / 60;
                int to = scene.wrap().toSecondOfDay() / 60;
                call = Math.min(call, from);
                wrap = Math.max(wrap, to <= from ? to + MINUTES_A_DAY : to);
            }
            return call == Integer.MAX_VALUE ? null : new int[] {call, wrap};
        }

        /** For each date, the index of the day whose work an order of the blocks puts on it. */
        private int[] daysInOrder(int[] order) {
            int[] days = new int[dates.size()];
            int at = 0;
            for (int b : order) {
                for (int day = runs.get(b)[0]; day <= runs.get(b)[1]; day++) {
                    days[at++] = day;
                }
            }
            return days;
        }

        private long waits(String name, int[] takesFrom) {
            int first = -1;
            int last = -1;
            int worked = 0;
            for (int day = 0; day < takesFrom.length; day++) {
                if (cast(takesFrom[day]).contains(name)) {
                    first = first < 0 ? day : first;
                    last = day;
                    worked++;
                }
            }
            long span = options.payDaysOff() ? ChronoUnit.DAYS.between(dates.get(first), dates.get(last)) + 1 : last - first + 1;
            return span - worked;
        }

        private List<Broken> brokenNow(ShootingProblem problem, int[] now) {
            List<Broken> broken = new ArrayList<>();
            for (int day = 0; day < dates.size(); day++) {
                LocalDate date = dates.get(day);
                cast(day).stream().filter(name -> away(name, date)).forEach(name -> broken.add(new Broken(Rule.CAST_AWAY, date, name, null)));
                venues(day).stream().filter(venue -> shut(venue, date))
                        .forEach(venue -> broken.add(new Broken(Rule.VENUE_UNAVAILABLE, date, null, venue)));
            }
            for (int b = 1; b < now.length; b++) {
                int day = runs.get(b)[0];
                if (problem.daysOffAfter()[day - 1] == 0 && problem.tooClose()[b - 1][b]) {
                    broken.add(new Broken(Rule.SHORT_REST, dates.get(day), null, null));
                }
            }
            if (options.venuesTogether()) {
                ShootOrder.splitVenues(problem, now).forEach(venue -> broken.add(new Broken(Rule.VENUE_SPLIT, null, null, venue)));
            }
            return broken;
        }

        /** The scenes whose dates change, each with its new ones. */
        private List<Move> moves(int[] takesFrom) {
            Map<UUID, Move> moves = new LinkedHashMap<>();
            for (int day = 0; day < takesFrom.length; day++) {
                long shift = ChronoUnit.DAYS.between(dates.get(takesFrom[day]), dates.get(day));
                for (SceneWork scene : shift == 0 ? List.<SceneWork>of() : work(takesFrom[day])) {
                    moves.putIfAbsent(scene.id(), new Move(scene.id(), scene.start().plusDays(shift), scene.end().plusDays(shift)));
                }
            }
            return List.copyOf(moves.values());
        }
    }
}
