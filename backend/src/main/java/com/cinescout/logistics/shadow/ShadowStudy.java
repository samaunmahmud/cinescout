package com.cinescout.logistics.shadow;

import com.cinescout.logistics.GeoPoint;
import com.cinescout.logistics.shadow.ShadowCalculator.Blocker;
import com.cinescout.logistics.shadow.ShadowDay.BlockerSummary;
import com.cinescout.logistics.shadow.ShadowDay.SpotCheck;
import com.cinescout.logistics.solar.SolarCalculator;
import com.cinescout.logistics.solar.SolarDay;
import com.cinescout.logistics.solar.SunPosition;
import com.cinescout.logistics.solar.TimeWindow;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Walks a shoot day minute by minute and asks, at each step, whether a building stands between the venue
 * and the sun. What comes out is the hours the spot is really in sun, the hours it is in the shade of
 * something, and which buildings take the light.
 *
 * <p>The question a scout asks on site — "does the sun get in here, and when?" — is answered here from the
 * map rather than by standing in the street at four in the afternoon.
 */
public final class ShadowStudy {

    /** How often the day is sampled. Five minutes is finer than a call sheet is written to. */
    static final int STEP_MINUTES = 5;

    private ShadowStudy() {
    }

    /**
     * @param solarDay the same day's sun, whose path supplies the moments of the scene's own time
     * @param buildings everything near enough to shade the spot
     */
    public static ShadowDay day(LocalDate date, GeoPoint spot, ZoneId zone, SolarDay solarDay, List<Building> buildings) {
        long start = date.atStartOfDay(zone).toEpochSecond();
        long end = date.plusDays(1).atStartOfDay(zone).toEpochSecond();
        long step = STEP_MINUTES * 60L;

        List<TimeWindow> sun = new ArrayList<>();
        List<TimeWindow> shade = new ArrayList<>();
        // One entry per building, with how long it shades the spot and how near it comes to it.
        Map<Building, int[]> shadeByBuilding = new LinkedHashMap<>();

        Boolean runIsSun = null;
        long runStarted = start;
        int sunMinutes = 0;
        int shadeMinutes = 0;

        for (long at = start; at < end; at += step) {
            OffsetDateTime moment = OffsetDateTime.ofInstant(Instant.ofEpochSecond(at), zone);
            SunPosition position = SolarCalculator.position(moment, spot);
            Boolean isSun = null;
            if (position.elevation() >= ShadowCalculator.MIN_USEFUL_ELEVATION) {
                Optional<Blocker> blocker = ShadowCalculator.blocker(spot, buildings, position.azimuth(), position.elevation());
                isSun = blocker.isEmpty();
                if (isSun) {
                    sunMinutes += STEP_MINUTES;
                } else {
                    shadeMinutes += STEP_MINUTES;
                    Blocker worst = blocker.get();
                    int[] tally = shadeByBuilding.computeIfAbsent(worst.building(), b -> new int[] {0, Integer.MAX_VALUE});
                    tally[0] += STEP_MINUTES;
                    tally[1] = Math.min(tally[1], (int) Math.round(worst.distanceMeters()));
                }
            }
            if (!java.util.Objects.equals(isSun, runIsSun)) {
                close(sun, shade, runIsSun, runStarted, at, zone);
                runIsSun = isSun;
                runStarted = at;
            }
        }
        close(sun, shade, runIsSun, runStarted, end, zone);

        List<SpotCheck> moments = solarDay == null || solarDay.sunPath() == null ? List.of()
                : solarDay.sunPath().stream().map(position -> check(spot, buildings, position)).toList();

        List<BlockerSummary> blockers = shadeByBuilding.entrySet().stream()
                .map(entry -> new BlockerSummary(entry.getKey().label(), round(entry.getKey().heightMeters()),
                        entry.getKey().heightEstimated(), entry.getValue()[1], entry.getValue()[0]))
                .sorted(Comparator.comparingInt(BlockerSummary::minutes).reversed())
                .toList();

        return new ShadowDay(date, List.copyOf(sun), List.copyOf(shade), sunMinutes, shadeMinutes, moments, blockers,
                summary(sunMinutes, shadeMinutes, blockers));
    }

    /** Whether the sun reaches the spot at one moment of the shoot. */
    private static SpotCheck check(GeoPoint spot, List<Building> buildings, SunPosition position) {
        String clock = "%02d:%02d".formatted(position.at().getHour(), position.at().getMinute());
        if (position.elevation() < ShadowCalculator.MIN_USEFUL_ELEVATION) {
            return new SpotCheck(position.at(), false, false, null, "The sun is down at " + clock);
        }
        Optional<Blocker> blocker = ShadowCalculator.blocker(spot, buildings, position.azimuth(), position.elevation());
        if (blocker.isEmpty()) {
            return new SpotCheck(position.at(), true, false, null,
                    "Sun on the spot at %s, from %s".formatted(clock, position.compass()));
        }
        Blocker worst = blocker.get();
        return new SpotCheck(position.at(), true, true, worst.building().label(),
                "In the shadow of %s at %s (%s m, %s m away)".formatted(worst.building().label(), clock,
                        round(worst.building().heightMeters()), Math.round(worst.distanceMeters())));
    }

    private static void close(List<TimeWindow> sun, List<TimeWindow> shade, Boolean wasSun, long from, long to, ZoneId zone) {
        if (wasSun == null || to <= from) {
            return;
        }
        TimeWindow window = new TimeWindow(
                OffsetDateTime.ofInstant(Instant.ofEpochSecond(from), zone),
                OffsetDateTime.ofInstant(Instant.ofEpochSecond(to), zone));
        (wasSun ? sun : shade).add(window);
    }

    private static String summary(int sunMinutes, int shadeMinutes, List<BlockerSummary> blockers) {
        if (sunMinutes + shadeMinutes == 0) {
            return "The sun does not get above the horizon here on this day.";
        }
        if (shadeMinutes == 0) {
            return "Nothing on the map shades this spot: it is in sun whenever the sun is up.";
        }
        String worst = blockers.isEmpty() ? "" : ", mostly " + blockers.getFirst().name();
        if (sunMinutes == 0) {
            return "The buildings around it keep this spot in shade all day%s.".formatted(worst);
        }
        return "%s of sun on the spot and %s in the shade of a building%s."
                .formatted(hours(sunMinutes), hours(shadeMinutes), worst);
    }

    private static String hours(int minutes) {
        Duration duration = Duration.ofMinutes(minutes);
        long whole = duration.toHours();
        long rest = duration.toMinutesPart();
        if (whole == 0) {
            return rest + " min";
        }
        return rest == 0 ? whole + "h" : "%dh %02dm".formatted(whole, rest);
    }

    private static double round(double meters) {
        return Math.round(meters * 10) / 10.0;
    }
}
