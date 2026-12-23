package com.cinescout.logistics.solar;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * The moon on one shoot day at one place, in the location's local time, for night exteriors.
 *
 * @param moonrise             null when the moon does not rise that day, which happens about once a month
 * @param moonset              null when it does not set that day
 * @param illuminationPercent  how much of the disc is lit at local midnight at the end of the day, the middle
 *                             of the night this day leads into
 * @param phase                "Waxing gibbous", "Full moon" and so on, at the same moment
 * @param moonlitDarkness      when the moon is up and the sun is more than 6 degrees down: the hours in which
 *                             moonlight is the light you have
 * @param moonPath             where the moon is at the same moments as the sun's path, so a DoP can see which
 *                             way the light comes from; empty when the shoot's times are unknown
 * @param summary              the phase, the light and the hours, in one line for a call sheet
 */
public record MoonDay(
        LocalDate date,
        OffsetDateTime moonrise,
        OffsetDateTime moonset,
        int illuminationPercent,
        String phase,
        List<TimeWindow> moonlitDarkness,
        List<MoonPosition> moonPath,
        String summary
) {
}
