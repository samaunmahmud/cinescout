package com.cinescout.logistics.shadow;

import com.cinescout.logistics.GeoPoint;

import java.util.List;

/**
 * A building near the venue, as OpenStreetMap has it: its outline and how tall it is.
 *
 * @param name      what the map calls it, or null
 * @param outline   the footprint, in order; the first and last points may be the same
 * @param heightMeters   top of the structure above the ground it stands on
 * @param minHeightMeters bottom of the structure, for something that starts above the ground (a bridge); 0 normally
 * @param heightEstimated true when the height came from the number of floors rather than a measured tag
 */
public record Building(
        String name,
        List<GeoPoint> outline,
        double heightMeters,
        double minHeightMeters,
        boolean heightEstimated
) {
    public Building {
        outline = List.copyOf(outline);
    }

    /** What to call it in a sentence. */
    public String label() {
        return name != null && !name.isBlank() ? name : "an unnamed building";
    }
}
