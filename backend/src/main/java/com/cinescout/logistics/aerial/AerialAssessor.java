package com.cinescout.logistics.aerial;

import com.cinescout.logistics.LogisticsReport.Aerial;
import com.cinescout.logistics.LogisticsReport.AerialDay;
import com.cinescout.logistics.LogisticsReport.AerialHour;
import com.cinescout.logistics.LogisticsReport.FlyingWindow;
import com.cinescout.logistics.LogisticsReport.SectionStatus;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Turns an hourly forecast into an answer to the question an aerial unit actually asks: can we fly the shot,
 * and when.
 *
 * <p>A crew reading a weather app reads the 10-metre wind, because that is the height weather is measured at.
 * A drone holding a shot at 100 metres is in a different wind. {@link WindProfile} reads the forecast's own
 * higher levels to say what that wind is; this class compares it against what the aircraft is published to
 * take, hour by hour, and collects the stretches that are worth flying.
 *
 * <p>An hour is {@code GROUNDED} when the estimated gust at the flight height reaches the aircraft's in-flight
 * limit, or the mean wind alone does. It is {@code MARGINAL} when the gust reaches
 * {@value AircraftLimits#MARGINAL_FRACTION} of that limit, leaving under a fifth of it in reserve; that
 * fraction is a planning reserve chosen here, not a rule from anywhere. Taking off and landing is checked
 * separately, against the 10-metre wind and the aircraft's lower take-off limit, because that is the air the
 * aircraft is in while it is near the ground and near the crew.
 */
public final class AerialAssessor {

    private AerialAssessor() {
    }

    /** The section for a venue whose hourly wind could not be fetched. */
    public static Aerial unavailable(String message, AircraftLimits limits) {
        return section(SectionStatus.UNAVAILABLE, message, limits, List.of());
    }

    /**
     * Reads the hours into a day-by-day verdict.
     *
     * @param hours  every hour fetched, in any order; hours with no usable wind are reported as unknown
     * @param status {@code PARTIAL} when some shoot days were out of the forecast's reach
     */
    public static Aerial assess(List<HourlyWind> hours, AircraftLimits limits, SectionStatus status, String message) {
        Map<LocalDate, List<AerialHour>> byDate = new LinkedHashMap<>();
        hours.stream()
                .filter(hour -> hour != null && hour.time() != null)
                .sorted(Comparator.comparing(HourlyWind::time))
                .forEach(hour -> byDate.computeIfAbsent(hour.time().toLocalDate(), date -> new ArrayList<>())
                        .add(hour(hour, limits)));

        List<AerialDay> days = new ArrayList<>();
        byDate.forEach((date, dayHours) -> days.add(day(date, dayHours)));
        return section(status, message, limits, days);
    }

    private static AerialHour hour(HourlyWind wind, AircraftLimits limits) {
        Double atHeight = WindProfile.at(wind.levels(), limits.heightMeters());
        Double gustAtHeight = WindProfile.gustAt(wind.speed10m(), wind.gust10m(), atHeight);
        LocalTime time = wind.time().toLocalTime();

        if (atHeight == null) {
            return new AerialHour(time, wind.speed10m(), null, null, null,
                    "The forecast reported no wind at any height for this hour.");
        }

        // The peak the aircraft has to hold against: the gust where one could be worked out, else the mean.
        double peak = gustAtHeight != null ? gustAtHeight : atHeight;
        boolean canLand = wind.speed10m() == null || wind.speed10m() < limits.takeoffKmh();

        FlyingVerdict verdict;
        String reason;
        if (peak >= limits.inFlightKmh()) {
            verdict = FlyingVerdict.GROUNDED;
            reason = String.format("%s at %d m reaches %s, the aircraft's in-flight limit of %s.",
                    gustAtHeight != null ? "Gusts" : "Wind", limits.heightMeters(), kmh(peak), kmh(limits.inFlightKmh()));
        } else if (!canLand) {
            verdict = FlyingVerdict.GROUNDED;
            reason = String.format("Wind at 10 m is %s, over the %s the aircraft takes off and lands in.",
                    kmh(wind.speed10m()), kmh(limits.takeoffKmh()));
        } else if (peak >= limits.marginalKmh()) {
            verdict = FlyingVerdict.MARGINAL;
            reason = String.format("%s at %d m reaches %s, inside the %s limit but with little in reserve.",
                    gustAtHeight != null ? "Gusts" : "Wind", limits.heightMeters(), kmh(peak), kmh(limits.inFlightKmh()));
        } else {
            verdict = FlyingVerdict.FLYABLE;
            reason = String.format("Wind at %d m is %s, against a %s limit.",
                    limits.heightMeters(), kmh(atHeight), kmh(limits.inFlightKmh()));
        }
        return new AerialHour(time, wind.speed10m(), round(atHeight), round(gustAtHeight), verdict, reason);
    }

    private static AerialDay day(LocalDate date, List<AerialHour> hours) {
        FlyingVerdict worst = null;
        for (AerialHour hour : hours) {
            if (hour.verdict() != null) {
                worst = hour.verdict().worse(worst);
            }
        }
        List<FlyingWindow> windows = windows(hours);
        String summary;
        if (worst == null) {
            summary = "No wind forecast for this day.";
        } else if (windows.isEmpty()) {
            summary = "Nothing flyable: the wind is over the aircraft's limit all day.";
        } else {
            long flyable = windows.stream().filter(w -> w.verdict() == FlyingVerdict.FLYABLE).count();
            summary = flyable > 0
                    ? flyable + (flyable == 1 ? " window" : " windows") + " comfortably inside the limit."
                    : "Flyable only with little in reserve; keep a ground fallback for the shot.";
        }
        return new AerialDay(date, worst, summary, hours, windows);
    }

    /**
     * The stretches of consecutive hours the aircraft could work in, flyable and marginal kept apart so a
     * window with nothing in reserve is never read as a good one. A window's end is the start of the last
     * hour in it, so a window shown as 09:00 to 11:00 covers three forecast hours.
     */
    private static List<FlyingWindow> windows(List<AerialHour> hours) {
        List<FlyingWindow> windows = new ArrayList<>();
        LocalTime from = null;
        LocalTime last = null;
        FlyingVerdict running = null;
        for (AerialHour hour : hours) {
            FlyingVerdict verdict = hour.verdict();
            boolean usable = verdict == FlyingVerdict.FLYABLE || verdict == FlyingVerdict.MARGINAL;
            if (usable && verdict == running) {
                last = hour.time();
                continue;
            }
            if (running != null) {
                windows.add(new FlyingWindow(from, last, running));
                running = null;
            }
            if (usable) {
                from = hour.time();
                last = hour.time();
                running = verdict;
            }
        }
        if (running != null) {
            windows.add(new FlyingWindow(from, last, running));
        }
        return windows;
    }

    private static Aerial section(SectionStatus status, String message, AircraftLimits limits, List<AerialDay> days) {
        return new Aerial(status, message, limits.aircraft(), limits.inFlightKmh(), limits.takeoffKmh(),
                limits.heightMeters(), limits.aboveOpenCategoryCeiling(), days, caveats(limits));
    }

    /** What the reader has to know for the section not to be misleading. */
    private static List<String> caveats(AircraftLimits limits) {
        List<String> caveats = new ArrayList<>();
        caveats.add("Wind above 10 m is interpolated between the forecast's own 10, 80, 120 and 180 m levels, "
                + "on a logarithm of height. It is a forecast, not a measurement: check the wind on site.");
        caveats.add("Gusts are forecast at 10 m only. The figure at flight height carries the 10 m gust factor up, "
                + "which overstates gusts aloft because turbulence weakens with height. It is an estimate.");
        caveats.add("The wind limits are the manufacturer's, measured in controlled conditions with nothing fitted "
                + "beyond the camera. Treat them as a ceiling to plan under, not a guarantee.");
        if (limits.aboveOpenCategoryCeiling()) {
            caveats.add("At " + limits.heightMeters() + " m this shot is above the Open Category's "
                    + AircraftLimits.OPEN_CATEGORY_CEILING_METERS + " m (400 ft) ceiling, so it needs an "
                    + "operational authorisation from the CAA.");
        }
        caveats.add("This says nothing about whether you may fly here. Airspace restrictions are not held in "
                + "CineScout: check the venue against the NATS UAS restriction zone service, and allow 21 days "
                + "for a restricted-airspace request.");
        return caveats;
    }

    private static String kmh(double speed) {
        return Math.round(speed) + " km/h";
    }

    private static Double round(Double speed) {
        return speed == null ? null : Math.round(speed * 10) / 10.0;
    }
}
