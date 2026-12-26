package com.cinescout.logistics.shadow;

import com.cinescout.logistics.solar.TimeWindow;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * Whether the sun actually reaches the venue on one shoot day, once the buildings around it are taken
 * into account, in the location's local time.
 *
 * @param sunOnTheSpot  when the sun is up and no building is in the way
 * @param inShade       when the sun is up but a building blocks it
 * @param sunMinutes    how long the spot is in direct sun
 * @param shadeMinutes  how long it is in the shade of a building while the sun is up
 * @param atMoments     the answer at each moment of the scene's own time, in the order the sun's path uses
 * @param blockers      the buildings that take the most light, the worst first
 * @param summary       the day in one line for a call sheet
 */
public record ShadowDay(
        LocalDate date,
        List<TimeWindow> sunOnTheSpot,
        List<TimeWindow> inShade,
        int sunMinutes,
        int shadeMinutes,
        List<SpotCheck> atMoments,
        List<BlockerSummary> blockers,
        String summary
) {

    /**
     * What the spot has at one moment.
     *
     * @param inShade  true when a building is between the spot and the sun
     * @param blockedBy the building's name, or "an unnamed building"; null when the sun reaches the spot
     * @param text     the answer in words: "In the shadow of Hanover House at 16:00"
     */
    public record SpotCheck(OffsetDateTime at, boolean sunUp, boolean inShade, String blockedBy, String text) {
    }

    /** @param minutes how long this building shades the spot on this day */
    public record BlockerSummary(String name, double heightMeters, boolean heightEstimated, int distanceMeters, int minutes) {
    }
}
