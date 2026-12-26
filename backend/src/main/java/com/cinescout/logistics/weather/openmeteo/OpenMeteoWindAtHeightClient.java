package com.cinescout.logistics.weather.openmeteo;

import com.cinescout.logistics.GeoPoint;
import com.cinescout.logistics.LogisticsException;
import com.cinescout.logistics.LogisticsException.Kind;
import com.cinescout.logistics.ProviderHttp;
import com.cinescout.logistics.aerial.HourlyWind;
import com.cinescout.logistics.aerial.WindAtHeightClient;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Hourly wind at height from Open-Meteo's forecast API ({@code GET /v1/forecast}), keyless.
 *
 * <p>It reports wind speed at 10, 80, 120 and 180 metres above ground and gusts at 10 metres only, in km/h by
 * default. {@code timezone=auto} makes the hours come back in the venue's own time zone, which is the zone the
 * rest of the report is shown in, so no conversion is needed here.
 *
 * <p>The default model is a blend of several, and a coarser model filling a gap may not carry every height, so
 * any level can come back null for an hour. That is passed through rather than guessed at.
 */
public class OpenMeteoWindAtHeightClient implements WindAtHeightClient {

    private static final Logger log = LoggerFactory.getLogger(OpenMeteoWindAtHeightClient.class);

    private static final String SERVICE = "Open-Meteo";
    private static final String HOURLY = "wind_speed_10m,wind_speed_80m,wind_speed_120m,wind_speed_180m,wind_gusts_10m";

    private final WebClient forecastApi;
    private final OpenMeteoProperties props;

    public OpenMeteoWindAtHeightClient(WebClient forecastApi, OpenMeteoProperties props) {
        this.forecastApi = forecastApi;
        this.props = props;
    }

    @Override
    public int forecastDaysAhead() {
        return props.forecastDaysAhead();
    }

    @Override
    public Mono<List<HourlyWind>> hourly(GeoPoint point, LocalDate from, LocalDate to) {
        Mono<List<HourlyWind>> call = forecastApi.get()
                .uri(uri -> uri.path("/v1/forecast")
                        .queryParam("latitude", ProviderHttp.coordinate(point.latitude()))
                        .queryParam("longitude", ProviderHttp.coordinate(point.longitude()))
                        .queryParam("hourly", HOURLY)
                        .queryParam("timezone", "auto")
                        .queryParam("start_date", from)
                        .queryParam("end_date", to)
                        .build())
                .retrieve()
                .onStatus(HttpStatusCode::isError, this::toException)
                .bodyToMono(Response.class)
                .switchIfEmpty(Mono.error(() -> new LogisticsException(Kind.UNAVAILABLE, SERVICE + " returned an empty response")))
                .map(OpenMeteoWindAtHeightClient::toHours);
        return ProviderHttp.guardTransport(call, SERVICE, props.timeout());
    }

    private Mono<Throwable> toException(ClientResponse response) {
        int status = response.statusCode().value();
        return response.bodyToMono(Response.class)
                .map(body -> body.reason() == null ? "" : ": " + body.reason())
                .onErrorReturn("")
                .defaultIfEmpty("")
                .map(reason -> {
                    LogisticsException error = LogisticsException.forStatus(SERVICE, status);
                    return new LogisticsException(error.kind(), error.getMessage() + reason);
                });
    }

    private static List<HourlyWind> toHours(Response response) {
        Hourly hourly = response.hourly();
        if (hourly == null || hourly.time() == null) {
            throw new LogisticsException(Kind.UNAVAILABLE, SERVICE + " returned no hourly values");
        }
        List<HourlyWind> hours = new ArrayList<>(hourly.time().size());
        for (int i = 0; i < hourly.time().size(); i++) {
            LocalDateTime time = parse(hourly.time().get(i));
            if (time == null) {
                continue;
            }
            hours.add(new HourlyWind(time, at(hourly.speed10m(), i), at(hourly.speed80m(), i),
                    at(hourly.speed120m(), i), at(hourly.speed180m(), i), at(hourly.gust10m(), i)));
        }
        return List.copyOf(hours);
    }

    /** Open-Meteo's local-time stamps are {@code yyyy-MM-dd'T'HH:mm}, already in the venue's zone. */
    private static LocalDateTime parse(String time) {
        if (time == null) {
            return null;
        }
        try {
            return LocalDateTime.parse(time);
        } catch (DateTimeException e) {
            log.warn("{} returned an hour that is not a local date-time: {}", SERVICE, time);
            return null;
        }
    }

    private static Double at(List<Double> values, int index) {
        return values == null || index >= values.size() ? null : values.get(index);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Response(String timezone, Hourly hourly, String reason) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Hourly(List<String> time,
                  @JsonProperty("wind_speed_10m") List<Double> speed10m,
                  @JsonProperty("wind_speed_80m") List<Double> speed80m,
                  @JsonProperty("wind_speed_120m") List<Double> speed120m,
                  @JsonProperty("wind_speed_180m") List<Double> speed180m,
                  @JsonProperty("wind_gusts_10m") List<Double> gust10m) {
    }
}
