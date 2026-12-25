package com.cinescout.logistics.power;

/**
 * One lamp or other piece of kit the production means to plug in at a venue.
 *
 * @param name       what the crew calls it, e.g. "2k fresnel"
 * @param watts      what one of them draws
 * @param quantity   how many
 * @param continuous whether it is expected to run for three hours or more, which is the NEC's
 *                   definition of a continuous load (Article 100) and decides whether the 125%
 *                   sizing rule applies to it
 */
public record PowerLoad(String name, int watts, int quantity, boolean continuous) {

    public PowerLoad {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("a load needs a name");
        }
        name = name.strip();
        if (watts <= 0) {
            throw new IllegalArgumentException("watts must be more than 0, was " + watts);
        }
        if (quantity <= 0) {
            throw new IllegalArgumentException("quantity must be more than 0, was " + quantity);
        }
    }

    /** What all of them draw together. */
    public int totalWatts() {
        return watts * quantity;
    }
}
