package com.cinescout.logistics.solar;

import com.cinescout.logistics.GeoPoint;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.function.LongPredicate;

/**
 * Moonrise, moonset, phase and the hours of moonlit darkness for a place and date, computed locally from
 * Meeus, "Astronomical Algorithms" (chapters 47 and 48), with no external service.
 *
 * <p>A night exterior is lit by whatever the sky gives it, so a scout needs to know whether the moon is up
 * while it is dark, how much of it is lit and which way it is. Positions are geocentric and good to about a
 * degree, and rise and set times to a minute or two, which is the precision a call sheet uses.
 *
 * <p>As in {@link SolarCalculator}, the day is sampled once a minute and the stretches that matter are found
 * and then refined, so a day on which the moon never rises or never sets is simply a day with no event.
 */
public final class MoonCalculator {

    /**
     * Meeus's standard altitude for moonrise and moonset: the moon's centre 0.125 degrees above the horizon,
     * which allows for its mean parallax and for refraction.
     */
    static final double MOONRISE_ALTITUDE = 0.125;
    /** Darkness for this purpose: the sun more than 6 degrees down, the end of civil twilight. */
    static final double DARK_SUN_ELEVATION = -6;
    /**
     * A moon lit less than this gives a night exterior nothing to work with: a sliver a few per cent lit
     * is some twelve magnitudes fainter than a full moon, so it is listed as no moonlight at all rather
     * than as a window a gaffer would then have to discount.
     */
    static final double MIN_USEFUL_ILLUMINATION = 0.03;

    private static final long SAMPLE_SECONDS = 60;
    private static final int REFINE_STEPS = 6;

    private MoonCalculator() {
    }

    /**
     * The moon on one local day. {@code solarDay} supplies the moments the sun's path was taken at, so the
     * moon's direction is given for the same points of the shoot.
     */
    public static MoonDay day(LocalDate date, GeoPoint point, ZoneId zone, SolarDay solarDay) {
        long start = date.atStartOfDay(zone).toEpochSecond();
        long end = date.plusDays(1).atStartOfDay(zone).toEpochSecond();

        List<long[]> up = intervals(start, end, t -> altitude(t, point) >= MOONRISE_ALTITUDE);
        // Unlike the sun, the moon can be up twice in one local day: a stretch that is already open at
        // midnight did not rise today, and one still open at the next did not set, but the others did.
        OffsetDateTime moonrise = up.stream().filter(i -> i[0] > start).findFirst()
                .map(i -> local(i[0], zone)).orElse(null);
        OffsetDateTime moonset = up.stream().filter(i -> i[1] < end).reduce((a, b) -> b)
                .map(i -> local(i[1], zone)).orElse(null);

        // The middle of the night this day leads into, so the figure suits a night shoot rather than a noon one.
        long midnight = date.plusDays(1).atStartOfDay(zone).toEpochSecond();
        double lit = illuminatedFraction(midnight);

        List<TimeWindow> moonlit = lit < MIN_USEFUL_ILLUMINATION ? List.of() : intervals(start, end,
                t -> altitude(t, point) >= MOONRISE_ALTITUDE && SolarCalculator.elevation(t, point) < DARK_SUN_ELEVATION)
                .stream()
                .map(i -> new TimeWindow(local(i[0], zone), local(i[1], zone)))
                .toList();

        int percent = (int) Math.round(lit * 100);
        String phase = phase(midnight);

        List<MoonPosition> path = solarDay == null || solarDay.sunPath() == null ? List.of()
                : solarDay.sunPath().stream().map(sun -> position(sun.at(), point)).toList();

        return new MoonDay(date, moonrise, moonset, percent, phase, moonlit, path, summary(percent, phase, moonlit));
    }

    /** Where the moon is at {@code at}, seen from {@code point}. */
    public static MoonPosition position(OffsetDateTime at, GeoPoint point) {
        double[] horizontal = horizontal(at.toEpochSecond(), point);
        return MoonPosition.of(at, horizontal[0], horizontal[1]);
    }

    /** One line for the call sheet: the phase, how much is lit, and when that light is actually up. */
    private static String summary(int percent, String phase, List<TimeWindow> moonlit) {
        String moon = "%s, %d%% lit".formatted(phase, percent);
        if (percent < MIN_USEFUL_ILLUMINATION * 100) {
            return moon + ": too thin to light a night exterior, whether it is up or not.";
        }
        if (moonlit.isEmpty()) {
            return moon + ": no moonlight after dark, the moon is down whenever the sky is.";
        }
        StringBuilder times = new StringBuilder();
        for (TimeWindow window : moonlit) {
            times.append(times.isEmpty() ? "" : " and ")
                    .append("%s to %s".formatted(clock(window.start()), clock(window.end())));
        }
        return "%s: moonlight after dark %s.".formatted(moon, times);
    }

    private static String clock(OffsetDateTime at) {
        return "%02d:%02d".formatted(at.getHour(), at.getMinute());
    }

    private static OffsetDateTime local(long epochSecond, ZoneId zone) {
        return OffsetDateTime.ofInstant(java.time.Instant.ofEpochSecond(epochSecond), zone);
    }

    /** Every stretch of [start, end) in which {@code inBand} holds, edges refined to under a second. */
    private static List<long[]> intervals(long start, long end, LongPredicate inBand) {
        List<long[]> result = new ArrayList<>();
        Long openedAt = inBand.test(start) ? start : null;
        long previous = start;
        for (long t = start + SAMPLE_SECONDS; t <= end; t += SAMPLE_SECONDS) {
            long now = Math.min(t, end);
            boolean was = inBand.test(previous);
            boolean is = inBand.test(now);
            if (!was && is) {
                openedAt = edge(previous, now, inBand);
            } else if (was && !is) {
                result.add(new long[] {openedAt == null ? start : openedAt, edge(previous, now, inBand)});
                openedAt = null;
            }
            previous = now;
        }
        if (openedAt != null) {
            result.add(new long[] {openedAt, end});
        }
        return result;
    }

    /** The moment between {@code outside} and {@code inside} where the condition changes, by bisection. */
    private static long edge(long outside, long inside, LongPredicate inBand) {
        boolean insideHolds = inBand.test(inside);
        long low = outside;
        long high = inside;
        for (int i = 0; i < REFINE_STEPS; i++) {
            long middle = low + (high - low) / 2;
            if (inBand.test(middle) == insideHolds) {
                high = middle;
            } else {
                low = middle;
            }
        }
        return insideHolds ? high : low;
    }

    /** The moon's geocentric altitude in degrees, before refraction. */
    static double altitude(long epochSecond, GeoPoint point) {
        return horizontal(epochSecond, point)[1];
    }

    /** The moon's azimuth (clockwise from true north) and geocentric altitude, both in degrees. */
    static double[] horizontal(long epochSecond, GeoPoint point) {
        double t = julianCenturies(epochSecond);
        double[] ecliptic = eclipticPosition(t);
        double obliquity = Math.toRadians(obliquityDegrees(t));
        double longitude = Math.toRadians(ecliptic[0]);
        double latitude = Math.toRadians(ecliptic[1]);

        double rightAscension = Math.atan2(
                Math.sin(longitude) * Math.cos(obliquity) - Math.tan(latitude) * Math.sin(obliquity),
                Math.cos(longitude));
        double declination = Math.asin(Math.sin(latitude) * Math.cos(obliquity)
                + Math.cos(latitude) * Math.sin(obliquity) * Math.sin(longitude));

        double hourAngle = Math.toRadians(greenwichSiderealTime(epochSecond) + point.longitude()) - rightAscension;
        double observerLatitude = Math.toRadians(point.latitude());

        double altitude = Math.asin(Math.sin(observerLatitude) * Math.sin(declination)
                + Math.cos(observerLatitude) * Math.cos(declination) * Math.cos(hourAngle));
        double azimuth = Math.atan2(Math.sin(hourAngle),
                Math.cos(hourAngle) * Math.sin(observerLatitude) - Math.tan(declination) * Math.cos(observerLatitude));
        return new double[] {normalize(Math.toDegrees(azimuth) + 180), Math.toDegrees(altitude)};
    }

    /** How much of the moon's disc is lit, 0 to 1 (Meeus 48.1 to 48.3). */
    static double illuminatedFraction(long epochSecond) {
        double t = julianCenturies(epochSecond);
        double[] moon = eclipticPosition(t);
        double[] sun = sunPosition(t);
        double moonLatitude = Math.toRadians(moon[1]);
        double elongation = Math.acos(Math.cos(moonLatitude) * Math.cos(Math.toRadians(moon[0] - sun[0])));
        double sunDistanceKm = sun[1] * 149_597_870.7;
        double phaseAngle = Math.atan2(sunDistanceKm * Math.sin(elongation),
                moon[2] - sunDistanceKm * Math.cos(elongation));
        return (1 + Math.cos(phaseAngle)) / 2;
    }

    /** The phase in words, from how far the moon has moved round from the sun. */
    static String phase(long epochSecond) {
        double t = julianCenturies(epochSecond);
        double angle = normalize(eclipticPosition(t)[0] - sunPosition(t)[0]);
        String[] names = {"New moon", "Waxing crescent", "First quarter", "Waxing gibbous",
                "Full moon", "Waning gibbous", "Last quarter", "Waning crescent"};
        return names[(int) Math.floor((angle + 22.5) / 45) % 8];
    }

    /** Whether the moon is in the half of its month when it is filling out. */
    static boolean waxing(long epochSecond) {
        double t = julianCenturies(epochSecond);
        return normalize(eclipticPosition(t)[0] - sunPosition(t)[0]) < 180;
    }

    /**
     * The moon's apparent longitude and latitude in degrees and its distance in kilometres, from the main
     * periodic terms of Meeus 47 (the series are truncated, which costs about a hundredth of a degree).
     */
    static double[] eclipticPosition(double t) {
        double meanLongitude = normalize(218.3164477 + 481267.88123421 * t - 0.0015786 * t * t
                + t * t * t / 538841 - t * t * t * t / 65_194_000);
        double elongation = normalize(297.8501921 + 445267.1114034 * t - 0.0018819 * t * t
                + t * t * t / 545868 - t * t * t * t / 113_065_000);
        double sunAnomaly = normalize(357.5291092 + 35999.0502909 * t - 0.0001536 * t * t + t * t * t / 24_490_000);
        double moonAnomaly = normalize(134.9633964 + 477198.8675055 * t + 0.0087414 * t * t
                + t * t * t / 69699 - t * t * t * t / 14_712_000);
        double argumentOfLatitude = normalize(93.2720950 + 483202.0175233 * t - 0.0036539 * t * t
                - t * t * t / 3_526_000 + t * t * t * t / 863_310_000);
        double eccentricity = 1 - 0.002516 * t - 0.0000074 * t * t;

        double d = Math.toRadians(elongation);
        double m = Math.toRadians(sunAnomaly);
        double mp = Math.toRadians(moonAnomaly);
        double f = Math.toRadians(argumentOfLatitude);

        double longitudeSum = 6_288_774 * Math.sin(mp)
                + 1_274_027 * Math.sin(2 * d - mp)
                + 658_314 * Math.sin(2 * d)
                + 213_618 * Math.sin(2 * mp)
                - 185_116 * eccentricity * Math.sin(m)
                - 114_332 * Math.sin(2 * f)
                + 58_793 * Math.sin(2 * d - 2 * mp)
                + 57_066 * eccentricity * Math.sin(2 * d - m - mp)
                + 53_322 * Math.sin(2 * d + mp)
                + 45_758 * eccentricity * Math.sin(2 * d - m)
                - 40_923 * eccentricity * Math.sin(m - mp)
                - 34_720 * Math.sin(d)
                - 30_383 * eccentricity * Math.sin(m + mp)
                + 15_327 * Math.sin(2 * d - 2 * f)
                - 12_528 * Math.sin(mp + 2 * f)
                + 10_980 * Math.sin(mp - 2 * f)
                + 10_675 * Math.sin(4 * d - mp)
                + 10_034 * Math.sin(3 * mp)
                + 8_548 * Math.sin(4 * d - 2 * mp)
                - 7_888 * eccentricity * Math.sin(2 * d + m - mp)
                - 6_766 * eccentricity * Math.sin(2 * d + m)
                - 5_163 * Math.sin(d - mp)
                + 4_987 * eccentricity * Math.sin(d + m)
                + 4_036 * eccentricity * Math.sin(2 * d - m + mp)
                + 3_994 * Math.sin(2 * d + 2 * mp)
                + 3_861 * Math.sin(4 * d)
                + 3_665 * Math.sin(2 * d - 3 * mp)
                - 2_689 * eccentricity * Math.sin(m - 2 * mp)
                - 2_602 * Math.sin(2 * d - mp + 2 * f)
                + 2_390 * eccentricity * Math.sin(2 * d - m - 2 * mp)
                - 2_348 * Math.sin(d + mp)
                + 2_236 * eccentricity * eccentricity * Math.sin(2 * d - 2 * m)
                - 2_120 * eccentricity * Math.sin(m + 2 * mp)
                - 2_069 * eccentricity * eccentricity * Math.sin(2 * m)
                + 2_048 * eccentricity * eccentricity * Math.sin(2 * d - 2 * m - mp)
                - 1_773 * Math.sin(2 * d + mp - 2 * f)
                - 1_595 * Math.sin(2 * d + 2 * f)
                + 1_215 * eccentricity * Math.sin(4 * d - m - mp)
                - 1_110 * Math.sin(2 * mp + 2 * f);

        double latitudeSum = 5_128_122 * Math.sin(f)
                + 280_602 * Math.sin(mp + f)
                + 277_693 * Math.sin(mp - f)
                + 173_237 * Math.sin(2 * d - f)
                + 55_413 * Math.sin(2 * d - mp + f)
                + 46_271 * Math.sin(2 * d - mp - f)
                + 32_573 * Math.sin(2 * d + f)
                + 17_198 * Math.sin(2 * mp + f)
                + 9_266 * Math.sin(2 * d + mp - f)
                + 8_822 * Math.sin(2 * mp - f)
                + 8_216 * eccentricity * Math.sin(2 * d - m - f)
                + 4_324 * Math.sin(2 * d - 2 * mp - f)
                + 4_200 * Math.sin(2 * d + mp + f)
                - 3_359 * eccentricity * Math.sin(2 * d + m - f)
                + 2_463 * eccentricity * Math.sin(2 * d - m - mp + f)
                + 2_211 * eccentricity * Math.sin(2 * d - m + f)
                + 2_065 * eccentricity * Math.sin(2 * d - m - mp - f)
                - 1_870 * eccentricity * Math.sin(m - mp - f)
                + 1_828 * Math.sin(4 * d - mp - f)
                - 1_794 * eccentricity * Math.sin(m + f)
                - 1_749 * Math.sin(3 * f)
                - 1_565 * eccentricity * Math.sin(m - mp + f)
                - 1_491 * Math.sin(d + f)
                - 1_475 * eccentricity * Math.sin(m + mp + f)
                - 1_410 * eccentricity * Math.sin(m + mp - f)
                - 1_344 * eccentricity * Math.sin(m - f)
                - 1_335 * Math.sin(d - f)
                + 1_107 * Math.sin(3 * mp + f)
                + 1_021 * Math.sin(4 * d - f)
                + 833 * Math.sin(4 * d - mp + f);

        double distanceSum = -20_905_355 * Math.cos(mp)
                - 3_699_111 * Math.cos(2 * d - mp)
                - 2_955_968 * Math.cos(2 * d)
                - 569_925 * Math.cos(2 * mp)
                + 48_888 * eccentricity * Math.cos(m)
                - 3_149 * Math.cos(2 * f)
                + 246_158 * Math.cos(2 * d - 2 * mp)
                - 152_138 * eccentricity * Math.cos(2 * d - m - mp)
                - 170_733 * Math.cos(2 * d + mp)
                - 204_586 * eccentricity * Math.cos(2 * d - m)
                - 129_620 * eccentricity * Math.cos(m - mp)
                + 108_743 * Math.cos(d)
                + 104_755 * eccentricity * Math.cos(m + mp)
                + 10_321 * Math.cos(2 * d - 2 * f)
                + 79_661 * Math.cos(mp - 2 * f)
                - 34_782 * Math.cos(4 * d - mp)
                - 23_210 * Math.cos(3 * mp)
                - 21_636 * Math.cos(4 * d - 2 * mp)
                + 24_208 * eccentricity * Math.cos(2 * d + m - mp)
                + 30_824 * eccentricity * Math.cos(2 * d + m)
                - 8_379 * Math.cos(d - mp)
                - 16_675 * eccentricity * Math.cos(d + m)
                - 12_831 * eccentricity * Math.cos(2 * d - m + mp)
                - 10_445 * Math.cos(2 * d + 2 * mp)
                - 11_650 * Math.cos(4 * d)
                + 14_403 * Math.cos(2 * d - 3 * mp)
                - 7_003 * eccentricity * Math.cos(m - 2 * mp)
                + 10_056 * eccentricity * Math.cos(2 * d - m - 2 * mp)
                + 6_322 * Math.cos(d + mp)
                - 9_884 * eccentricity * eccentricity * Math.cos(2 * d - 2 * m)
                + 5_751 * eccentricity * Math.cos(m + 2 * mp)
                - 4_950 * eccentricity * eccentricity * Math.cos(2 * d - 2 * m - mp)
                + 4_130 * Math.cos(2 * d + mp - 2 * f)
                - 3_958 * eccentricity * Math.cos(4 * d - m - mp)
                + 3_258 * Math.cos(3 * d - mp)
                + 2_616 * eccentricity * Math.cos(2 * d + m + mp)
                - 1_897 * eccentricity * Math.cos(4 * d - m - 2 * mp)
                - 2_117 * eccentricity * eccentricity * Math.cos(2 * m - mp)
                + 2_354 * eccentricity * eccentricity * Math.cos(2 * d + 2 * m - mp);

        return new double[] {
                normalize(meanLongitude + longitudeSum / 1_000_000),
                latitudeSum / 1_000_000,
                385_000.56 + distanceSum / 1000
        };
    }

    /** The sun's apparent longitude in degrees and its distance in astronomical units (Meeus 25). */
    static double[] sunPosition(double t) {
        double meanLongitude = normalize(280.46646 + t * (36_000.76983 + t * 0.0003032));
        double anomaly = Math.toRadians(357.52911 + t * (35_999.05029 - 0.0001537 * t));
        double eccentricity = 0.016708634 - t * (0.000042037 + 0.0000001267 * t);
        double centre = Math.sin(anomaly) * (1.914602 - t * (0.004817 + 0.000014 * t))
                + Math.sin(2 * anomaly) * (0.019993 - 0.000101 * t)
                + Math.sin(3 * anomaly) * 0.000289;
        double trueAnomaly = anomaly + Math.toRadians(centre);
        double omega = Math.toRadians(125.04 - 1934.136 * t);
        double apparentLongitude = meanLongitude + centre - 0.00569 - 0.00478 * Math.sin(omega);
        double radiusVector = 1.000001018 * (1 - eccentricity * eccentricity)
                / (1 + eccentricity * Math.cos(trueAnomaly));
        return new double[] {normalize(apparentLongitude), radiusVector};
    }

    /** Mean obliquity of the ecliptic in degrees (Meeus 22.2). */
    private static double obliquityDegrees(double t) {
        return 23 + (26 + (21.448 - t * (46.815 + t * (0.00059 - t * 0.001813))) / 60) / 60;
    }

    /** Greenwich mean sidereal time in degrees (Meeus 12.4). */
    private static double greenwichSiderealTime(long epochSecond) {
        double julianDay = epochSecond / 86_400.0 + 2_440_587.5;
        double t = julianCenturies(epochSecond);
        return normalize(280.46061837 + 360.98564736629 * (julianDay - 2_451_545.0)
                + 0.000387933 * t * t - t * t * t / 38_710_000);
    }

    private static double julianCenturies(long epochSecond) {
        return (epochSecond / 86_400.0 + 2_440_587.5 - 2_451_545.0) / 36_525.0;
    }

    private static double normalize(double degrees) {
        double result = degrees % 360;
        return result < 0 ? result + 360 : result;
    }
}
