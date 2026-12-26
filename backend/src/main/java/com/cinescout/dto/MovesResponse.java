package com.cinescout.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Company moves: on each shoot day with more than one venue, the drive from one to the next in the day's order (by
 * call time, then script order).
 *
 * @param warnAfterMinutes a move longer than this is flagged {@code long}
 * @param attribution      the routing data's credit, to show with the times
 * @param carbon           what the whole schedule's moves cost the air, or null if none could be worked out
 */
public record MovesResponse(List<Day> days, int warnAfterMinutes, String attribution, Carbon carbon) {

    /**
     * @param date   the shoot day
     * @param moves  the drives, in the day's order
     * @param carbon what the day's moves cost the air, or null if none could be worked out
     */
    public record Day(LocalDate date, List<Move> moves, Carbon carbon) {
    }

    /**
     * The travel line of a carbon report: the one most tools leave at zero.
     *
     * @param kilograms   kg CO2e for the convoy over these kilometres
     * @param kilometres  what it was worked out from
     * @param convoy      what was assumed to be moving, in words
     * @param savingIfElectric kg CO2e the same journey would save with electric cars
     * @param text        the figure in a sentence, for a call sheet
     */
    public record Carbon(double kilograms, double kilometres, String convoy, double savingIfElectric, String text) {
    }

    /**
     * Whether the unit's vehicles fit along the drive: the check the app owes its own routing,
     * which is worked out with a car profile.
     *
     * @param verdict BLOCKED, TIGHT, UNKNOWN or CLEAR, the worst of the limits found
     * @param found   how many limits are recorded along the route. Zero means nobody has surveyed
     *                it, not that there are none
     * @param toCheck how many of them somebody has to go and look at
     * @param limits  the limits themselves, worst first
     * @param text    the verdict in a sentence, for a movement order
     */
    public record Clearance(String verdict, int found, int toCheck, List<Limit> limits, String text) {
    }

    /**
     * @param sort     HEIGHT, WIDTH or WEIGHT
     * @param verdict  what it means for the convoy
     * @param limit    the figure, in metres or tonnes; null when the tag carries none
     * @param raw      the tag's own text, so an unreadable one can be looked up and fixed
     * @param physical true when this is the structure's clearance rather than a posted sign
     */
    public record Limit(String sort, String verdict, String road, Double limit, String raw, boolean physical,
                        double latitude, double longitude, String text) {
    }

    public enum Status {
        /** Worked out: {@code minutes} and {@code kilometres} are set. */
        OK,
        /** One of the venues has no position on the map. */
        UNPLACED,
        /** No road between them. */
        NO_ROUTE,
        /** Not worked out yet (too many at once, or the shared call sheet, which never asks the router); load again later. */
        PENDING,
        /** The routing service could not be reached. */
        UNAVAILABLE
    }

    /**
     * @param minutes    the drive without traffic, rounded up; null unless OK
     * @param kilometres by road, to one decimal; null unless OK
     * @param tooLong    longer than the project's warning threshold
     * @param text       the move in words: "Starlite Diner to Neon Spoon Cafe: 21 min, 7.8 km by road"
     */
    public record Move(UUID fromLocationId, String fromName, UUID fromSceneId, UUID toLocationId, String toName, UUID toSceneId,
                       Status status, Integer minutes, Double kilometres, boolean tooLong, String text, Carbon carbon,
                       Clearance clearance) {
    }
}
