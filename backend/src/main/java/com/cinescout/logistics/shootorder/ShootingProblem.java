package com.cinescout.logistics.shootorder;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The question {@link ShootOrder} answers: which block of work goes on which of the shoot's dates.
 *
 * <p>The dates themselves never change. A shoot's calendar is fixed by the crew deal and the kit hire; what a
 * production argues about is what is shot on each of them.
 *
 * @param rates         what a day of waiting costs for each member of the cast, by index; 1 each to count days
 * @param blocks        the work, in the order it is scheduled now
 * @param daysOffAfter  for each shoot day but the last, how many calendar days off follow it
 * @param tooClose      {@code tooClose[a][b]}: b may not follow a on the very next day, because a wraps too late
 * @param venueTogether whether a venue, once started, must be finished before the unit goes anywhere else
 * @param payDaysOff    whether somebody held across days off is paid for those too
 */
public record ShootingProblem(long[] rates, List<Block> blocks, int[] daysOffAfter, boolean[][] tooClose,
                              boolean venueTogether, boolean payDaysOff) {

    /** Cast are kept in the bits of a {@code long}. */
    public static final int MOST_CAST = 62;

    /**
     * One or more shoot days that must stay together and in order: usually a single day, or several when a scene runs
     * across them.
     *
     * @param cast     who works on each of its days, one bit per member of the cast
     * @param venue    where it is shot, for keeping a venue's days together; -1 when that is not known
     * @param startNow which shoot day it starts on now, counted from 0
     * @param mayStart for each shoot day, whether the block may start there
     */
    public record Block(long[] cast, int venue, int startNow, boolean[] mayStart) {

        int days() {
            return cast.length;
        }

        /** Everybody who works at some point in it. */
        long everyone() {
            long all = 0;
            for (long day : cast) {
                all |= day;
            }
            return all;
        }
    }

    public ShootingProblem {
        if (rates.length > MOST_CAST) {
            throw new IllegalArgumentException("At most " + MOST_CAST + " cast, not " + rates.length);
        }
        int days = blocks.stream().mapToInt(Block::days).sum();
        if (daysOffAfter.length != Math.max(0, days - 1)) {
            throw new IllegalArgumentException("Need the days off after each of " + days + " shoot days but the last");
        }
    }

    int days() {
        return daysOffAfter.length + (blocks.isEmpty() ? 0 : 1);
    }

    /**
     * Some of the blocks on their own, with every rule dropped. Whatever these cost at best, the whole shoot costs at
     * least that for the same days: more work in between can only add waiting, and rules can only rule orders out.
     */
    ShootingProblem relaxedTo(List<Integer> chosen) {
        List<Block> some = new ArrayList<>();
        int days = chosen.stream().mapToInt(b -> blocks.get(b).days()).sum();
        boolean[] anywhere = new boolean[days];
        Arrays.fill(anywhere, true);
        int at = 0;
        for (int b : chosen) {
            Block block = blocks.get(b);
            some.add(new Block(block.cast(), -1, at, anywhere));
            at += block.days();
        }
        return new ShootingProblem(rates, some, new int[Math.max(0, days - 1)], new boolean[some.size()][some.size()], false, false);
    }
}
