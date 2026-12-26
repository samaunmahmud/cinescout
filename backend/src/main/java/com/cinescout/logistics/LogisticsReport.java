package com.cinescout.logistics;

import com.cinescout.domain.AcousticSensitivity;
import com.cinescout.logistics.aerial.FlyingVerdict;
import com.cinescout.logistics.noise.NoiseDay;
import com.cinescout.logistics.places.PlaceKind;
import com.cinescout.logistics.solar.SceneLight;
import com.cinescout.logistics.shadow.ShadowDay;
import com.cinescout.logistics.solar.MoonDay;
import com.cinescout.logistics.solar.SolarDay;
import com.cinescout.logistics.weather.WeatherPlan.Basis;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * Module B's answer for one location: the light, the weather and the surroundings on the shoot days.
 * It is cached on the location ({@code logistics_json}) exactly as it is returned. Weather and
 * surroundings come from outside services and can each be missing (see {@link SectionStatus}); the
 * solar section is computed locally and is always there.
 *
 * @param version     the shape of this record, bumped when it changes incompatibly
 * @param timeZone    the IANA zone every local time in the report is in; UTC if it could not be resolved
 * @param notes       caveats about the report as a whole, for the user to read
 * @param attribution credits the data licences require to be shown with the data
 */
public record LogisticsReport(
        int version,
        Instant generatedAt,
        Position position,
        String timeZone,
        ShootWindow shootWindow,
        Solar solar,
        Shadow shadow,
        Weather weather,
        Environment environment,
        QuietHours quietHours,
        UnitBase unitBase,
        Aerial aerial,
        List<String> notes,
        List<String> attribution
) {

    public static final int VERSION = 1;

    /** @param geocoded whether the coordinates were looked up from the venue's address or name for this report */
    public record Position(BigDecimal latitude, BigDecimal longitude, boolean geocoded) {
    }

    /**
     * @param assumed   the scene has no shoot dates, so the coming week was used
     * @param truncated the scene's window was longer than one report covers; only its start is included
     */
    public record ShootWindow(LocalDate start, LocalDate end, boolean assumed, boolean truncated) {
    }

    public enum SectionStatus {
        OK,
        /** Some shoot days could not be looked up. */
        PARTIAL,
        /** The provider could not be reached; try again later. */
        UNAVAILABLE
    }

    /**
     * @param timeOfDay  the scene's time of day as the parser extracted it; null if not parsed
     * @param sceneLight how that was read; null if it names no natural light, and then no scene windows
     * @param moonDays   the moon on each shoot day, for a scene shot in the dark; empty for a daylight scene and
     *                   null in reports made before it was added
     */
    public record Solar(String timeOfDay, SceneLight sceneLight, List<SolarDay> days, List<MoonDay> moonDays) {
    }

    /**
     * Whether the sun actually reaches the venue, once the buildings around it are taken into account.
     * Null in reports made before it was added.
     *
     * @param radiusMeters  how far around the venue buildings were looked for
     * @param buildingsUsed how many of them said enough about their height to cast a shadow
     * @param days          one entry per shoot day
     */
    public record Shadow(SectionStatus status, String message, int radiusMeters, int buildingsUsed, List<ShadowDay> days) {
    }

    public record Weather(SectionStatus status, String message, List<WeatherDay> days) {
    }

    /**
     * One shoot day's weather. Metric throughout.
     *
     * @param referenceDate the day the values are from: the shoot date, or the same date in an earlier year
     *                      when {@code basis} is {@code PAST_YEAR}
     * @param warnings      what the conditions mean for the shoot, in plain words
     */
    public record WeatherDay(
            LocalDate date,
            Basis basis,
            LocalDate referenceDate,
            String summary,
            Double temperatureMaxC,
            Double temperatureMinC,
            Double precipitationMm,
            Integer precipitationProbabilityPercent,
            Double windSpeedMaxKmh,
            Double windGustsMaxKmh,
            Integer cloudCoverPercent,
            List<String> warnings
    ) {
    }

    /**
     * @param acousticSensitivity how much the scene's sound matters, from the parser; null if unknown
     * @param noiseRisk           the loudest nearby source, adjusted for that sensitivity; null if unavailable
     * @param noiseSources        loudest and nearest first
     * @param nearbyServices      the nearest few of each kind, grouped by kind
     */
    public record Environment(
            SectionStatus status,
            String message,
            AcousticSensitivity acousticSensitivity,
            NoiseLevel noiseRisk,
            List<NoiseSource> noiseSources,
            List<NearbyService> nearbyServices
    ) {
    }

    public enum NoiseLevel { LOW, MEDIUM, HIGH }

    /**
     * When the nearby sources are expected to be heard on each shoot day, and the stretches left clear for
     * dialogue. Null in reports made before it was added.
     *
     * @param minQuietMinutes the shortest gap counted as a quiet window
     * @param days            one entry per shoot day, in order
     */
    public record QuietHours(SectionStatus status, String message, int minQuietMinutes, List<NoiseDay> days) {
    }

    /**
     * Where the trucks could park: open car parks, roadside bays and rest areas within {@code radiusMeters}, the
     * biggest first where the map says how big, then the nearest. Null in reports made before it was added.
     */
    public record UnitBase(SectionStatus status, String message, int radiusMeters, List<UnitBaseSite> sites) {
    }

    /**
     * @param kind             "Open car park", "Roadside bays (lay-by)", "Rest area" or "Car park"
     * @param capacity         spaces, where tagged
     * @param areaSquareMeters roughly, from its outline; null for a point
     */
    public record UnitBaseSite(String name, String kind, Integer capacity, Integer areaSquareMeters, int distanceMeters,
                               Double latitude, Double longitude) {
    }

    /**
     * Whether the aerial unit can fly the shot: the wind at the height it is flown at, against what the
     * aircraft is published to take. Null in reports made before it was added, and when the venue's project
     * has set no aerial shot.
     *
     * @param aircraft                 what the unit is flying, as the user named it; null if not named
     * @param inFlightLimitKmh         the aircraft's published in-flight wind limit
     * @param takeoffLimitKmh          its published limit for taking off and landing
     * @param heightMeters             the height above ground the shot is flown at
     * @param aboveOpenCategoryCeiling whether that height is above the Open Category's 120 m ceiling
     * @param caveats                  what the reader has to know for the figures not to mislead
     */
    public record Aerial(
            SectionStatus status,
            String message,
            String aircraft,
            double inFlightLimitKmh,
            double takeoffLimitKmh,
            int heightMeters,
            boolean aboveOpenCategoryCeiling,
            List<AerialDay> days,
            List<String> caveats
    ) {
    }

    /**
     * @param verdict the day's worst hour; null if no hour had a usable forecast
     * @param windows the stretches worth flying, flyable and marginal kept apart
     */
    public record AerialDay(
            LocalDate date,
            FlyingVerdict verdict,
            String summary,
            List<AerialHour> hours,
            List<FlyingWindow> windows
    ) {
    }

    /**
     * One hour at the venue, in its own time zone.
     *
     * @param speed10mKmh      the wind a weather app would show, at 10 m
     * @param speedAtHeightKmh the mean wind at the flight height, interpolated; null if no level was reported
     * @param gustAtHeightKmh  the estimated gust at that height; null when it could not be derived
     * @param verdict          null when the hour had no usable forecast
     */
    public record AerialHour(
            LocalTime time,
            Double speed10mKmh,
            Double speedAtHeightKmh,
            Double gustAtHeightKmh,
            FlyingVerdict verdict,
            String reason
    ) {
    }

    /** @param to the start of the last hour in the window, so 09:00 to 11:00 covers three hours */
    public record FlyingWindow(LocalTime from, LocalTime to, FlyingVerdict verdict) {
    }

    /** @param name null when the map has none */
    public record NoiseSource(PlaceKind kind, String name, int distanceMeters, NoiseLevel level, String advice) {
    }

    /** @param latitude null (with longitude) for places without a single position */
    public record NearbyService(PlaceKind kind, String name, int distanceMeters, Double latitude, Double longitude) {
    }
}
