package com.cinescout.logistics.power;

import java.util.List;

/**
 * Whether the venue's supply carries the production's load, and the arithmetic behind the answer.
 *
 * @param verdict           the short answer
 * @param connectedWatts    everything added up
 * @param continuousWatts   the part expected to run three hours or more
 * @param requiredAmps      the supply current the NEC's sizing rule asks for: non-continuous plus
 *                          125% of continuous, divided by the voltage, rounded up
 * @param availableAmps     the breaker ratings added up
 * @param circuitsNeeded    how many of the venue's circuits the load fills, packing largest first
 *                          and keeping each circuit within the 80% figure
 * @param unplaceable       loads too big for a single circuit at 80%, which need their own supply
 * @param shortfallWatts    how much more you need than the supply can carry continuously, or 0
 * @param explanation       the reasoning in plain words, for the person reading the page
 */
public record PowerPlan(
        Verdict verdict,
        int connectedWatts,
        int continuousWatts,
        int requiredAmps,
        int availableAmps,
        int circuitsNeeded,
        List<String> unplaceable,
        int shortfallWatts,
        List<String> explanation) {

    public enum Verdict {
        /** The stated supply carries it with the 80% figure respected. */
        FITS,
        /** It fits the breakers but leaves little room, so one more lamp would not. */
        TIGHT,
        /** It does not fit: a generator or a second supply is needed. */
        NEEDS_MORE_POWER,
        /** No usable circuits were recorded, so everything has to come from a generator. */
        NO_SUPPLY_RECORDED
    }

    public PowerPlan {
        unplaceable = List.copyOf(unplaceable);
        explanation = List.copyOf(explanation);
    }
}
