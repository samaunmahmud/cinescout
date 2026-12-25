package com.cinescout.logistics.power;

/**
 * What the venue says it can give you, as told to the recce. Nobody can look this up: it comes from
 * the owner or from reading the board, so the numbers are only as good as the answer.
 *
 * @param volts        nominal supply voltage: 230 in the UK and most of Europe, 120 in North America
 * @param circuitAmps  the rating of one circuit's breaker
 * @param circuitCount how many such circuits the production may actually use
 */
public record PowerSupply(int volts, int circuitAmps, int circuitCount) {

    public PowerSupply {
        if (volts <= 0) {
            throw new IllegalArgumentException("volts must be more than 0, was " + volts);
        }
        if (circuitAmps <= 0) {
            throw new IllegalArgumentException("circuitAmps must be more than 0, was " + circuitAmps);
        }
        if (circuitCount < 0) {
            throw new IllegalArgumentException("circuitCount cannot be negative, was " + circuitCount);
        }
    }

    /** Every circuit's breaker rating added up. Not what you may draw continuously: see the 80% rule. */
    public int totalAmps() {
        return circuitAmps * circuitCount;
    }

    /** One circuit at its full breaker rating, in watts. */
    public int wattsPerCircuit() {
        return circuitAmps * volts;
    }
}
