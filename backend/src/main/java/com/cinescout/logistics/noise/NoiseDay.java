package com.cinescout.logistics.noise;

import java.time.LocalDate;
import java.util.List;

/**
 * One shoot day's answer to "will it be quiet when we are shooting?", in the venue's local time.
 *
 * @param date          the shoot day
 * @param dayShape      what kind of day it is for the sources that keep a calendar
 * @param shootWindow   the hours the day was judged over: the scene's call to wrap where it has them,
 *                      otherwise the assumed working day
 * @param shootWindowAssumed true when the scene has no call and wrap time, so a default working day was used
 * @param sources       each nearby source and when it is expected to be heard inside the shoot window;
 *                      a source expected to be silent all day is included with no windows, because
 *                      "the school is closed on Sunday" is worth saying
 * @param quiet         stretches of the shoot window with no expected source at all, longest first; the
 *                      windows dialogue can be recorded in
 * @param coveredMinutes how much of the shoot window has at least one source expected
 */
public record NoiseDay(
        LocalDate date,
        DayShape dayShape,
        LocalWindow shootWindow,
        boolean shootWindowAssumed,
        List<SourceDay> sources,
        List<LocalWindow> quiet,
        long coveredMinutes
) {

    /**
     * One source on one day.
     *
     * @param kind     its {@link com.cinescout.logistics.places.PlaceKind}, as a name so the report stays
     *                 readable in JSON
     * @param windows  when it is expected inside the shoot window; empty when it is expected to be silent,
     *                 or when its hours fall entirely outside the shoot window
     * @param allDay   true when no rhythm is known for this kind, so it could be heard at any hour
     * @param basis    why these hours, in one sentence
     */
    public record SourceDay(
            String kind,
            String name,
            int distanceMeters,
            List<LocalWindow> windows,
            boolean allDay,
            boolean assumed,
            String basis
    ) {
    }

    /** True when no source at all is expected during the shoot window. */
    public boolean clear() {
        return coveredMinutes == 0;
    }
}
