package com.cinescout.logistics.aerial;

import com.cinescout.logistics.GeoPoint;
import reactor.core.publisher.Mono;

import java.time.LocalDate;
import java.util.List;

/**
 * A forecast of wind at more than one height, which is what an aerial unit needs and a daily summary cannot
 * give. Neutral in front of the provider, like {@link com.cinescout.logistics.weather.WeatherClient} and
 * {@link com.cinescout.logistics.places.PlacesClient}.
 */
public interface WindAtHeightClient {

    /**
     * The hourly wind at a venue over a range of dates, inclusive, in the venue's own time zone.
     *
     * @throws com.cinescout.logistics.LogisticsException as a failed {@code Mono} when the provider cannot be read
     */
    Mono<List<HourlyWind>> hourly(GeoPoint point, LocalDate from, LocalDate to);

    /** How far ahead this provider's hourly forecast reaches, in days, today included. */
    int forecastDaysAhead();
}
