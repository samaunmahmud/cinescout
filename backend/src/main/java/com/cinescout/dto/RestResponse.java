package com.cinescout.dto;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * How much rest the schedule leaves between one day's wrap and the next day's call.
 *
 * <p>The hours are on the call sheet weeks before anybody works them, so a schedule that cannot be
 * worked safely is visible in advance rather than noticed on the night.
 *
 * @param days          every shoot day with its length, longest first
 * @param rests         every gap between consecutive shoot days, shortest first
 * @param runs          runs of consecutive long days, which is the pattern rather than any single shift
 * @param overTwelve    days longer than twelve hours
 * @param overFourteen  days longer than fourteen
 * @param breaches      turnarounds under the ten hours collective agreements provide
 * @param travelBreaks  turnarounds that clear ten on paper and not once the overnight move is counted
 * @param movesKnown    how many overnight moves had a distance on record
 * @param movesUnknown  how many did not, and so were left out rather than guessed at
 * @param limitation    what these figures are not
 */
public record RestResponse(
        List<Worked> days,
        List<Rest> rests,
        List<Run> runs,
        int overTwelve,
        int overFourteen,
        int breaches,
        int travelBreaks,
        int movesKnown,
        int movesUnknown,
        String summary,
        String limitation
) {

    /**
     * @param hours    the day's length in words, as a call sheet reads it
     * @param overnight true when the wrap is the next morning: a night shoot, or a Friday into Saturday
     */
    public record Worked(LocalDate date, String venue, LocalTime call, LocalTime wrap, String hours,
                         int minutes, boolean overnight, boolean overTwelve, boolean overFourteen) {
    }

    /**
     * @param onPaper      wrap to call, which is what an agreement measures
     * @param afterMove    the same less the overnight unit move, or null when that is not on record.
     *                     Still the most rest available: a journey between the base and wherever
     *                     people sleep is on top of it and is not known here
     * @param moveTaken    how much was taken off, for showing the working
     * @param from, to     the venues the move is between, or null when there is no move to make
     */
    public record Rest(LocalDate fromDate, LocalDate toDate, String onPaper, int onPaperMinutes,
                       String afterMove, Integer afterMoveMinutes, String moveTaken,
                       String fromVenue, String toVenue,
                       boolean breachesFloor, boolean underTwelve, boolean travelBreaks) {
    }

    public record Run(LocalDate from, LocalDate to, int days, String longest) {
    }
}
