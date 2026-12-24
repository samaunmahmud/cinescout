package com.cinescout.logistics.schedulerisk;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Whether a shoot schedule survives its own weather.
 *
 * <p>Weather is the variable nobody controls and almost nobody budgets properly. The usual method
 * is a rule of thumb — set aside a fifth of the schedule and hope — which is the same answer for a
 * July interior shoot in Spain and a November exterior on the west coast of Scotland. When the
 * contingency runs out the choice is overtime or dropping coverage, and by then the decision is
 * being made at six in the morning by somebody who has not slept.
 *
 * <p>CineScout already knows where every scene shoots, which are exterior, what weather each one
 * needs, and what the weather there has actually done for the last twenty years. That is enough to
 * replace the rule of thumb with arithmetic.
 *
 * <p>Each shoot day gets its own probability of being unworkable, from the historical record for
 * that place and that part of the year. The days then combine exactly rather than by simulation:
 * because each day has a different probability, the number lost follows a Poisson binomial, which
 * is computed here by convolution. Exactness is worth having — a Monte Carlo with ten thousand
 * runs still wobbles in the tail, and the tail is the part a producer is buying insurance against.
 *
 * <p>What this deliberately does not claim: it is a climatology, not a forecast. It says what
 * Octobers there are usually like, which is the right question in pre-production and the wrong one
 * the week before. A day with a cover set is not counted as lost, because the unit shoots
 * something — that is what cover sets are for, and a model that ignored them would recommend
 * contingency the production has already bought.
 *
 * <p>Pure arithmetic: no Spring, no network, so every figure can be checked.
 */
public final class ScheduleRisk {

    /** Below this many years of record, a frequency is too thin to quote as a probability. */
    public static final int MIN_YEARS = 5;

    private ScheduleRisk() {
    }

    /**
     * One shoot day and how likely the weather is to stop it.
     *
     * @param washoutProbability the share of comparable days in the record that were unworkable
     * @param yearsOfRecord      how many years that share rests on
     * @param covered            true when a cover set exists, so a washout costs nothing
     */
    public record Day(java.time.LocalDate date, String venue, boolean exterior,
                      double washoutProbability, int yearsOfRecord, boolean covered, String why) {

        /** The probability that this day actually costs the schedule a day. */
        public double costProbability() {
            return !exterior || covered ? 0 : washoutProbability;
        }
    }

    /**
     * What the schedule's weather exposure comes to.
     *
     * @param distribution    the chance of losing exactly 0, 1, 2 ... days, in order
     * @param expectedLost    the mean number of days lost
     * @param overrunChance   the chance of losing more days than the contingency allows
     * @param needForEighty   contingency days needed to be 80% safe
     * @param needForNinety   and 95%
     * @param riskiest        the days most likely to go, worst first
     * @param thinEvidence    days whose probability rests on too few years to quote
     */
    public record Assessment(int shootDays, int exteriorDays, int coveredDays, int contingencyDays,
                             double[] distribution, double expectedLost, double overrunChance,
                             int needForEighty, int needForNinety, List<Day> riskiest,
                             List<Day> thinEvidence, String summary) {
    }

    /**
     * Reads a schedule.
     *
     * @param days            every shoot day, with its own washout probability
     * @param contingencyDays weather days the schedule already allows for
     */
    public static Assessment assess(List<Day> days, int contingencyDays) {
        List<Day> schedule = days == null ? List.of() : days;
        if (schedule.isEmpty()) {
            return new Assessment(0, 0, 0, contingencyDays, new double[]{1.0}, 0, 0, 0, 0,
                    List.of(), List.of(), "No shoot days to assess yet.");
        }
        double[] probabilities = schedule.stream().mapToDouble(Day::costProbability).toArray();
        double[] distribution = poissonBinomial(probabilities);

        double expected = 0;
        for (double p : probabilities) {
            expected += p;
        }
        double overrun = tailAbove(distribution, contingencyDays);
        int exterior = (int) schedule.stream().filter(Day::exterior).count();
        int covered = (int) schedule.stream().filter(day -> day.exterior() && day.covered()).count();

        List<Day> riskiest = schedule.stream()
                .filter(day -> day.costProbability() > 0)
                .sorted(Comparator.comparingDouble(Day::costProbability).reversed())
                .limit(5)
                .toList();
        List<Day> thin = schedule.stream()
                .filter(day -> day.exterior() && day.yearsOfRecord() < MIN_YEARS)
                .toList();

        int eighty = daysFor(distribution, 0.80);
        int ninety = daysFor(distribution, 0.95);
        return new Assessment(schedule.size(), exterior, covered, contingencyDays, distribution,
                expected, overrun, eighty, ninety, riskiest, thin,
                summarise(schedule.size(), exterior, covered, contingencyDays, expected, overrun,
                        eighty, ninety, thin.size()));
    }

    /**
     * The exact distribution of how many of these days are lost.
     *
     * <p>Each day has its own probability, so the count is Poisson binomial rather than binomial.
     * Built by convolution: start certain of nothing lost, then fold in one day at a time. O(n²),
     * which for a schedule of a few hundred days is nothing, and exact where a simulation is not.
     *
     * @return index {@code k} holds the probability of losing exactly {@code k} days
     */
    public static double[] poissonBinomial(double[] probabilities) {
        double[] distribution = new double[probabilities.length + 1];
        distribution[0] = 1;
        int size = 0;
        for (double p : probabilities) {
            double safe = Math.min(1, Math.max(0, p));
            size++;
            // Backwards, so each step reads the previous row rather than the one being written.
            for (int k = size; k >= 1; k--) {
                distribution[k] = distribution[k] * (1 - safe) + distribution[k - 1] * safe;
            }
            distribution[0] *= 1 - safe;
        }
        return distribution;
    }

    /** The chance of losing strictly more than {@code allowed} days. */
    public static double tailAbove(double[] distribution, int allowed) {
        double total = 0;
        for (int k = Math.max(0, allowed + 1); k < distribution.length; k++) {
            total += distribution[k];
        }
        return Math.max(0, Math.min(1, total));
    }

    /** The fewest contingency days that cover the schedule with at least this much confidence. */
    public static int daysFor(double[] distribution, double confidence) {
        double running = 0;
        for (int k = 0; k < distribution.length; k++) {
            running += distribution[k];
            if (running >= confidence - 1e-12) {
                return k;
            }
        }
        return distribution.length - 1;
    }

    private static String summarise(int shootDays, int exterior, int covered, int contingency,
                                    double expected, double overrun, int eighty, int ninety, int thin) {
        if (exterior == 0) {
            return "Nothing in this schedule shoots outside, so the weather cannot cost you a day.";
        }
        StringBuilder said = new StringBuilder();
        said.append(exterior).append(" of ").append(shootDays).append(" days shoot outside");
        if (covered > 0) {
            said.append(", ").append(covered).append(" of them with a cover set");
        }
        said.append(". On the weather those places have actually had, you would expect to lose about ")
                .append(String.format(Locale.UK, "%.1f", expected))
                .append(expected == 1 ? " day" : " days").append(". ");

        if (contingency >= ninety) {
            said.append("Your ").append(contingency).append(" weather ")
                    .append(contingency == 1 ? "day covers" : "days cover")
                    .append(" that comfortably — 95% of the time you would not use them all.");
        } else if (contingency >= eighty) {
            said.append("Your ").append(contingency).append(" weather ")
                    .append(contingency == 1 ? "day is" : "days are")
                    .append(" enough four times in five, but ").append(ninety)
                    .append(" would make it nineteen in twenty.");
        } else {
            said.append("You have allowed ").append(contingency)
                    .append(contingency == 1 ? " weather day" : " weather days").append(", and there is a ")
                    .append(Math.round(overrun * 100)).append("% chance of needing more than that. ")
                    .append(eighty).append(" would get you to four times in five and ").append(ninety)
                    .append(" to nineteen in twenty.");
        }
        if (thin > 0) {
            said.append(" ").append(thin).append(thin == 1 ? " day rests" : " days rest")
                    .append(" on too few years of record to put a figure on; they are listed rather"
                            + " than guessed at.");
        }
        said.append(" This is what those weeks are usually like, not a forecast: useful now,"
                + " worthless the week before.");
        return said.toString();
    }

    /**
     * What the historical record says about one calendar window at one place.
     *
     * <p>An empirical frequency with a Wilson score interval, because a washout rate from eight
     * Octobers is not the same number as one from eighty, and the usual normal interval runs past
     * 100% exactly where these rates live.
     *
     * @param unworkable how many comparable days in the record were unworkable
     * @param observed   how many comparable days there were
     */
    public record Frequency(int unworkable, int observed, double rate, double low, double high,
                            int years) {

        /** True when there is enough record to quote the rate rather than list the gap. */
        public boolean dependable() {
            return years >= MIN_YEARS;
        }
    }

    private static final double Z_95 = 1.959963984540054;

    /** The washout rate and how sure of it we are. */
    public static Frequency frequency(int unworkable, int observed, int years) {
        if (observed <= 0) {
            return new Frequency(0, 0, Double.NaN, Double.NaN, Double.NaN, years);
        }
        double rate = unworkable / (double) observed;
        double z2 = Z_95 * Z_95;
        double denominator = 1 + z2 / observed;
        double centre = rate + z2 / (2 * observed);
        double spread = Z_95 * Math.sqrt(rate * (1 - rate) / observed + z2 / (4.0 * observed * observed));
        return new Frequency(unworkable, observed, rate,
                Math.max(0, (centre - spread) / denominator),
                Math.min(1, (centre + spread) / denominator), years);
    }

    /** The days the model would move first, given where the cover sets already are. */
    public static List<Day> worthCovering(Assessment assessment) {
        List<Day> worth = new ArrayList<>();
        for (Day day : assessment.riskiest()) {
            if (!day.covered()) {
                worth.add(day);
            }
        }
        return worth;
    }
}
