package com.cinescout.logistics.shootorder;

import com.cinescout.logistics.shootorder.ShootingProblem.Block;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * Finds the order to shoot in that pays the cast least for waiting.
 *
 * <p>Somebody who works on Monday and Friday is usually paid for the days between. Which days those are depends only
 * on the order the work is shot in, so changing the order changes the bill without changing anything on screen. The
 * research literature calls it the talent scheduling problem; it is NP-hard, so no method known is quick for every
 * size of shoot.
 *
 * <p><b>Up to {@value #EXACT_BLOCKS} blocks the answer is exact</b>, by dynamic programming over sets. The idea that
 * makes it work: who is waiting on a day depends on <em>which</em> work came before it and never on the order that
 * work was done in. So of all the ways to have shot a given set of blocks, only the cheapest need be remembered, and
 * twenty blocks take about a million sets instead of 2.4 billion billion orders.
 *
 * <p><b>Past that it searches, and says so.</b> The result then carries a floor no order can beat, worked out
 * separately from the search, so the gap between the two is the most that could still be saved. It never calls an
 * order the best unless the floor proves it.
 *
 * <p>Among orders that cost the same, it takes the one that moves the fewest blocks: nobody should be asked to rebook
 * a day for nothing.
 *
 * <p>Pure: no Spring, no database, no clock.
 */
public final class ShootOrder {

    /** The most blocks solved exactly. Each one more doubles the work and the memory. */
    public static final int EXACT_BLOCKS = 20;

    /** The most set-and-last-block combinations held at once: about 20 MB. */
    private static final int MOST_STATES = 1 << 21;

    /** How many neighbouring blocks the search for a bigger shoot reorders at a time, each time exactly. */
    private static final int WINDOW = 11;

    /** Blocks to a group when working out the floor. */
    private static final int FLOOR_GROUP = 13;

    /** How many times the search for a bigger shoot starts again from a shaken-up order. */
    private static final int SHAKES = 12;

    private static final long NONE = Long.MAX_VALUE;

    private final ShootingProblem problem;
    private final List<Block> blocks;
    private final int count;

    private ShootOrder(ShootingProblem problem) {
        this.problem = problem;
        this.blocks = problem.blocks();
        this.count = blocks.size();
    }

    /**
     * @param order  block indexes in shooting order; null when none was found
     * @param cost   what the waiting costs in that order
     * @param floor  what no order allowed by the rules can cost less than
     * @param proven true when nothing cheaper exists or, with no order, when none is possible at all; false when the
     *               shoot was too big to be sure
     */
    public record Result(int[] order, long cost, long floor, boolean proven) {
    }

    public static Result solve(ShootingProblem problem) {
        return new ShootOrder(problem).solve();
    }

    /**
     * What the waiting costs in a given order, counted straight from the definition: for each of the cast, the days
     * between their first and last that they do not work. Kept apart from the search so that the one checks the other.
     */
    public static long cost(ShootingProblem problem, int[] order) {
        List<Long> days = new ArrayList<>();
        for (int b : order) {
            for (long working : problem.blocks().get(b).cast()) {
                days.add(working);
            }
        }
        long total = 0;
        for (int who = 0; who < problem.rates().length; who++) {
            int first = -1;
            int last = -1;
            int worked = 0;
            for (int day = 0; day < days.size(); day++) {
                if ((days.get(day) >> who & 1) == 1) {
                    first = first < 0 ? day : first;
                    last = day;
                    worked++;
                }
            }
            if (worked == 0) {
                continue;
            }
            long waiting = last - first + 1 - worked;
            for (int day = first; problem.payDaysOff() && day < last; day++) {
                waiting += problem.daysOffAfter()[day];
            }
            total += waiting * problem.rates()[who];
        }
        return total;
    }

    /** Whether an order keeps every rule. */
    public static boolean allowed(ShootingProblem problem, int[] order) {
        int at = 0;
        for (int i = 0; i < order.length; i++) {
            Block block = problem.blocks().get(order[i]);
            if (!block.mayStart()[at]) {
                return false;
            }
            if (i > 0 && problem.daysOffAfter()[at - 1] == 0 && problem.tooClose()[order[i - 1]][order[i]]) {
                return false;
            }
            at += block.days();
        }
        return !problem.venueTogether() || splitVenues(problem, order).isEmpty();
    }

    /** The venues an order leaves and later comes back to. */
    public static List<Integer> splitVenues(ShootingProblem problem, int[] order) {
        List<Integer> left = new ArrayList<>();
        List<Integer> split = new ArrayList<>();
        int here = -1;
        for (int b : order) {
            int venue = problem.blocks().get(b).venue();
            if (venue == here && venue >= 0) {
                continue;
            }
            if (here >= 0) {
                left.add(here);
            }
            if (left.contains(venue) && !split.contains(venue)) {
                split.add(venue);
            }
            here = venue;
        }
        return split;
    }

    private Result solve() {
        int[] now = inOrder(count);
        if (count == 0) {
            return new Result(now, 0, 0, true);
        }
        if (count <= EXACT_BLOCKS && fits(now)) {
            int[] best = arrange(new int[0], now, new int[0]);
            if (best == null) {
                return new Result(null, 0, 0, true);
            }
            long cost = cost(problem, best);
            return new Result(best, cost, cost, true);
        }
        return searched();
    }

    /** The answer for a shoot too big to solve exactly. Package-private so that the tests can try it on shoots that are not. */
    static Result searched(ShootingProblem problem) {
        return new ShootOrder(problem).searched();
    }

    private Result searched() {
        int[] now = inOrder(count);
        int[] best = allowed(problem, now) ? searchAgain(search(now)) : null;
        long floor = floor(best == null ? now : best);
        if (best == null) {
            return new Result(null, 0, floor, false);
        }
        long cost = cost(problem, best);
        return new Result(best, cost, floor, cost == floor);
    }

    private static int[] inOrder(int size) {
        int[] order = new int[size];
        for (int i = 0; i < size; i++) {
            order[i] = i;
        }
        return order;
    }

    private boolean fits(int[] window) {
        return (long) groups(window, -1).size() << window.length <= MOST_STATES;
    }

    /**
     * Blocks that rule out exactly the same followers are the same block as far as the next choice goes, so the search
     * only has to remember which kind it shot last. With ordinary hours there is one kind; with night shoots, a few.
     */
    private List<boolean[]> groups(int[] window, int before) {
        List<boolean[]> kinds = new ArrayList<>();
        kinds.add(before < 0 ? new boolean[count] : problem.tooClose()[before]);
        for (int b : window) {
            if (kindOf(kinds, b) < 0) {
                kinds.add(problem.tooClose()[b]);
            }
        }
        return kinds;
    }

    private int kindOf(List<boolean[]> kinds, int block) {
        for (int kind = 0; kind < kinds.size(); kind++) {
            if (Arrays.equals(kinds.get(kind), problem.tooClose()[block])) {
                return kind;
            }
        }
        return -1;
    }

    /**
     * The cheapest way to order {@code window} between what comes before and after it, which stay as they are; null when
     * no order keeps the rules. With nothing before or after, that is the whole answer.
     */
    private int[] arrange(int[] before, int[] window, int[] after) {
        int n = window.length;
        int sets = 1 << n;
        List<boolean[]> kinds = groups(window, before.length == 0 ? -1 : before[before.length - 1]);
        int k = kinds.size();
        int[] kind = new int[n];
        long[] everyone = new long[n];
        for (int i = 0; i < n; i++) {
            kind[i] = kindOf(kinds, window[i]);
            everyone[i] = blocks.get(window[i]).everyone();
        }
        long doneBefore = castOf(before);
        long neededAfter = castOf(after);
        int firstDay = daysOf(before);
        List<VenueUse> venues = venueUses(before, window, after);

        // Costs carry the number of blocks moved in their last digits, so that a tie on money is settled by it.
        long scale = count + 1L;
        long[] best = new long[sets * k];
        short[] from = new short[sets * k];
        Arrays.fill(best, NONE);
        best[0] = 0;

        for (int set = 0; set < sets - 1; set++) {
            if (!reached(best, set * k, k)) {
                continue;
            }
            long done = doneBefore;
            long once = neededAfter;
            long twice = 0;
            int day = firstDay;
            for (int i = 0; i < n; i++) {
                if ((set >> i & 1) == 1) {
                    done |= everyone[i];
                    day += blocks.get(window[i]).days();
                } else {
                    twice |= once & everyone[i];
                    once |= everyone[i];
                }
            }
            int unfinished = unfinishedVenue(venues, set);
            boolean nextDay = day > 0 && problem.daysOffAfter()[day - 1] == 0;
            for (int i = 0; i < n; i++) {
                if ((set >> i & 1) == 1) {
                    continue;
                }
                Block block = blocks.get(window[i]);
                if (!block.mayStart()[day] || unfinished >= 0 && block.venue() != unfinished) {
                    continue;
                }
                // Who is still needed once this block is done: anybody wanted twice, or wanted once by something else.
                long later = twice | once & ~everyone[i] | neededAfter;
                long step = waiting(block, day, done, later) * scale + (day == block.startNow() ? 0 : 1);
                int to = (set | 1 << i) * k + kind[i];
                for (int last = 0; last < k; last++) {
                    long soFar = best[set * k + last];
                    if (soFar == NONE || nextDay && kinds.get(last)[window[i]]) {
                        continue;
                    }
                    if (soFar + step < best[to]) {
                        best[to] = soFar + step;
                        from[to] = (short) (i * k + last);
                    }
                }
            }
        }
        return trace(best, from, kinds, window, after, firstDay);
    }

    private static boolean reached(long[] best, int at, int k) {
        for (int last = 0; last < k; last++) {
            if (best[at + last] != NONE) {
                return true;
            }
        }
        return false;
    }

    /** Walks the winning choices backwards from the finished set. */
    private int[] trace(long[] best, short[] from, List<boolean[]> kinds, int[] window, int[] after, int firstDay) {
        int k = kinds.size();
        int full = (1 << window.length) - 1;
        int day = firstDay + daysOf(window);
        boolean nextDay = after.length > 0 && problem.daysOffAfter()[day - 1] == 0;
        int last = -1;
        for (int candidate = 0; candidate < k; candidate++) {
            long cost = best[full * k + candidate];
            if (cost != NONE && !(nextDay && kinds.get(candidate)[after[0]]) && (last < 0 || cost < best[full * k + last])) {
                last = candidate;
            }
        }
        if (last < 0) {
            return null;
        }
        int[] order = new int[window.length];
        int set = full;
        for (int place = window.length - 1; place >= 0; place--) {
            int step = from[set * k + last];
            order[place] = window[step / k];
            set &= ~(1 << step / k);
            last = step % k;
        }
        return order;
    }

    /** What the block's own days cost in waiting, and any paid days off straight after each of them. */
    private long waiting(Block block, int day, long done, long later) {
        long[] cast = block.cast();
        long total = 0;
        for (int i = 0; i < cast.length; i++) {
            long stillToCome = later;
            for (int rest = i + 1; rest < cast.length; rest++) {
                stillToCome |= cast[rest];
            }
            total += rateOf(done & stillToCome & ~cast[i]);
            done |= cast[i];
            if (problem.payDaysOff() && day + i < problem.daysOffAfter().length) {
                total += problem.daysOffAfter()[day + i] * rateOf(done & stillToCome);
            }
        }
        return total;
    }

    private long rateOf(long people) {
        long total = 0;
        for (long left = people; left != 0; left &= left - 1) {
            total += problem.rates()[Long.numberOfTrailingZeros(left)];
        }
        return total;
    }

    /**
     * One venue as a window of blocks sees it.
     *
     * @param blocks  which of the window's blocks are there, one bit each
     * @param started whether the unit was there before the window
     * @param goesOn  whether it is there again after the window
     */
    private record VenueUse(int venue, int blocks, boolean started, boolean goesOn) {

        boolean unfinished(int set) {
            boolean begun = started || (set & blocks) != 0;
            return begun && (goesOn || (set & blocks) != blocks);
        }
    }

    private List<VenueUse> venueUses(int[] before, int[] window, int[] after) {
        List<VenueUse> uses = new ArrayList<>();
        if (!problem.venueTogether()) {
            return uses;
        }
        for (int venue : blocks.stream().mapToInt(Block::venue).filter(v -> v >= 0).distinct().toArray()) {
            int there = 0;
            for (int i = 0; i < window.length; i++) {
                there |= blocks.get(window[i]).venue() == venue ? 1 << i : 0;
            }
            uses.add(new VenueUse(venue, there, uses(before, venue), uses(after, venue)));
        }
        return uses;
    }

    private boolean uses(int[] some, int venue) {
        return Arrays.stream(some).anyMatch(b -> blocks.get(b).venue() == venue);
    }

    /** The venue that has been started and not finished once {@code set} is done; -1 for none, or none that is known. */
    private static int unfinishedVenue(List<VenueUse> uses, int set) {
        for (VenueUse use : uses) {
            if (use.unfinished(set)) {
                return use.venue();
            }
        }
        return -1;
    }

    private long castOf(int[] some) {
        long all = 0;
        for (int b : some) {
            all |= blocks.get(b).everyone();
        }
        return all;
    }

    private int daysOf(int[] some) {
        int days = 0;
        for (int b : some) {
            days += blocks.get(b).days();
        }
        return days;
    }

    // --- shoots too big to solve exactly -----------------------------------------------------------

    /**
     * Improves an allowed order until neither of two moves helps: reordering a run of neighbours exactly, and lifting
     * one block out to put it back elsewhere. Every order it passes through is allowed, so stopping at any point is safe.
     */
    private int[] search(int[] start) {
        int[] best = start;
        long cost = value(best);
        for (boolean better = true; better; ) {
            better = false;
            for (int at = 0; at < count; at += WINDOW / 2) {
                int end = Math.min(count, at + WINDOW);
                int[] window = Arrays.copyOfRange(best, at, end);
                int[] arranged = arrange(Arrays.copyOf(best, at), window, Arrays.copyOfRange(best, end, count));
                if (arranged == null) {
                    continue;
                }
                int[] next = best.clone();
                System.arraycopy(arranged, 0, next, at, arranged.length);
                if (value(next) < cost && allowed(problem, next)) {
                    best = next;
                    cost = value(next);
                    better = true;
                }
            }
            for (int take = 0; take < count; take++) {
                for (int put = 0; put < count; put++) {
                    int[] next = moved(best, take, put);
                    if (value(next) < cost && allowed(problem, next)) {
                        best = next;
                        cost = value(next);
                        better = true;
                    }
                }
            }
        }
        return best;
    }

    /**
     * One search stops at the first order it cannot improve, which may be far from the best. So the best so far is
     * shaken up and searched again a few times. The shaking is random but always the same, so that asking twice about
     * one schedule gives one answer.
     */
    private int[] searchAgain(int[] found) {
        Random random = new Random(count);
        int[] best = found;
        for (int again = 0; again < SHAKES; again++) {
            int[] shaken = search(shake(best, random));
            if (value(shaken) < value(best)) {
                best = shaken;
            }
        }
        return best;
    }

    /** A few blocks lifted out and put back anywhere the rules allow. */
    private int[] shake(int[] order, Random random) {
        int[] shaken = order;
        for (int i = 0; i < count; i++) {
            int[] next = moved(shaken, random.nextInt(count), random.nextInt(count));
            if (allowed(problem, next)) {
                shaken = next;
            }
        }
        return shaken;
    }

    private static int[] moved(int[] order, int take, int put) {
        List<Integer> list = new ArrayList<>(Arrays.stream(order).boxed().toList());
        list.add(put, list.remove(take));
        return list.stream().mapToInt(Integer::intValue).toArray();
    }

    /** Cost first, then how many blocks move: the same measure the exact search uses. */
    private long value(int[] order) {
        long moved = 0;
        int day = 0;
        for (int b : order) {
            moved += day == blocks.get(b).startNow() ? 0 : 1;
            day += blocks.get(b).days();
        }
        return cost(problem, order) * (count + 1L) + moved;
    }

    /**
     * What no order can cost less than. The blocks are split into groups small enough to solve exactly, each as if the
     * others did not exist; the days of one group are not the days of another, so their costs can be added. Any split
     * gives a true floor, so a few are tried and the highest kept.
     */
    private long floor(int[] order) {
        int groups = (count + FLOOR_GROUP - 1) / FLOOR_GROUP;
        long highest = 0;
        for (int[] base : List.of(order, inOrder(count))) {
            List<List<Integer>> neighbours = new ArrayList<>();
            List<List<Integer>> spread = new ArrayList<>();
            for (int g = 0; g < groups; g++) {
                neighbours.add(new ArrayList<>());
                spread.add(new ArrayList<>());
            }
            for (int i = 0; i < count; i++) {
                neighbours.get(i * groups / count).add(base[i]);
                spread.get(i % groups).add(base[i]);
            }
            highest = Math.max(highest, Math.max(floorOf(neighbours), floorOf(spread)));
        }
        return highest;
    }

    private long floorOf(List<List<Integer>> split) {
        long total = 0;
        for (List<Integer> group : split) {
            ShootingProblem alone = problem.relaxedTo(group);
            total += cost(alone, new ShootOrder(alone).arrange(new int[0], inOrder(group.size()), new int[0]));
        }
        return total;
    }
}
