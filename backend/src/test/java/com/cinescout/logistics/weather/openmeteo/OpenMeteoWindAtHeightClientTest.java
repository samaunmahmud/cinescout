package com.cinescout.logistics.weather.openmeteo;

import com.cinescout.logistics.GeoPoint;
import com.cinescout.logistics.LogisticsException;
import com.cinescout.logistics.LogisticsException.Kind;
import com.cinescout.logistics.ProviderHttp;
import com.cinescout.logistics.aerial.HourlyWind;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.web.reactive.function.client.WebClient;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

/**
 * The response bodies are written to the shape Open-Meteo's forecast API documents for its hourly variables
 * (checked against <a href="https://open-meteo.com/en/docs">the API docs</a> on 2026-12-25); they are not
 * captured from a live call, as the build has no outbound network.
 */
class OpenMeteoWindAtHeightClientTest {

    private static final GeoPoint LONDON = new GeoPoint(51.5072, -0.1276);
    private static final LocalDate FROM = LocalDate.of(2026, 9, 23);
    private static final LocalDate TO = LocalDate.of(2026, 9, 23);

    private static final String HOURS = """
            {"latitude":51.5,"longitude":-0.12,"utc_offset_seconds":3600,"timezone":"Europe/London",
             "hourly_units":{"time":"iso8601","wind_speed_10m":"km/h"},
             "hourly":{"time":["2026-09-23T06:00","2026-09-23T07:00","2026-09-23T08:00"],
                       "wind_speed_10m":[11.2,12.6,14.0],
                       "wind_speed_80m":[19.4,21.2,23.0],
                       "wind_speed_120m":[22.0,24.1,26.3],
                       "wind_speed_180m":[25.2,27.4,29.8],
                       "wind_gusts_10m":[24.1,27.0,30.2]}}""";

    @RegisterExtension
    static WireMockExtension api = WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    private OpenMeteoWindAtHeightClient client() {
        return client(api.baseUrl(), Duration.ofSeconds(5));
    }

    private OpenMeteoWindAtHeightClient client(String baseUrl, Duration timeout) {
        OpenMeteoProperties props = new OpenMeteoProperties(baseUrl, baseUrl, 15, 30, timeout);
        return new OpenMeteoWindAtHeightClient(
                ProviderHttp.webClient(WebClient.builder(), baseUrl, timeout, "CineScout-test"), props);
    }

    private void stub(int status, String body) {
        api.stubFor(get(urlPathEqualTo("/v1/forecast")).willReturn(aResponse()
                .withStatus(status).withHeader("Content-Type", "application/json").withBody(body)));
    }

    @Test
    void everyHourComesBackWithItsFourLevelsAndItsSurfaceGust() {
        stub(200, HOURS);

        List<HourlyWind> hours = client().hourly(LONDON, FROM, TO).block();

        assertThat(hours).containsExactly(
                new HourlyWind(LocalDateTime.of(2026, 9, 23, 6, 0), 11.2, 19.4, 22.0, 25.2, 24.1),
                new HourlyWind(LocalDateTime.of(2026, 9, 23, 7, 0), 12.6, 21.2, 24.1, 27.4, 27.0),
                new HourlyWind(LocalDateTime.of(2026, 9, 23, 8, 0), 14.0, 23.0, 26.3, 29.8, 30.2));
    }

    @Test
    void theRequestAsksForEveryHeightTheForecastReportsAndTheVenuesOwnTimeZone() {
        stub(200, HOURS);

        client().hourly(LONDON, FROM, TO).block();

        api.verify(getRequestedFor(urlPathEqualTo("/v1/forecast"))
                .withQueryParam("latitude", equalTo("51.507200"))
                .withQueryParam("longitude", equalTo("-0.127600"))
                .withQueryParam("start_date", equalTo("2026-09-23"))
                .withQueryParam("end_date", equalTo("2026-09-23"))
                .withQueryParam("timezone", equalTo("auto"))
                .withQueryParam("hourly", equalTo(
                        "wind_speed_10m,wind_speed_80m,wind_speed_120m,wind_speed_180m,wind_gusts_10m"))
                .withHeader("User-Agent", equalTo("CineScout-test")));
    }

    @Test
    void aLevelTheBlendedModelDidNotCarryComesBackNullRatherThanGuessedAt() {
        stub(200, """
                {"timezone":"Europe/London","hourly":{"time":["2026-09-23T06:00"],
                 "wind_speed_10m":[11.2],"wind_speed_80m":[null],"wind_gusts_10m":[24.1]}}""");

        List<HourlyWind> hours = client().hourly(LONDON, FROM, TO).block();

        assertThat(hours).containsExactly(
                new HourlyWind(LocalDateTime.of(2026, 9, 23, 6, 0), 11.2, null, null, null, 24.1));
    }

    @Test
    void anHourWhoseStampCannotBeReadIsSkippedRatherThanFailingTheWholeDay() {
        stub(200, """
                {"timezone":"Europe/London","hourly":{"time":["not-a-time","2026-09-23T07:00"],
                 "wind_speed_10m":[11.2,12.6]}}""");

        List<HourlyWind> hours = client().hourly(LONDON, FROM, TO).block();

        assertThat(hours).hasSize(1);
        assertThat(hours.getFirst().time()).isEqualTo(LocalDateTime.of(2026, 9, 23, 7, 0));
    }

    @Test
    void aResponseWithNoHoursAtAllIsAnOutageNotAnEmptyAnswer() {
        stub(200, """
                {"timezone":"Europe/London"}""");

        Throwable thrown = catchThrowable(() -> client().hourly(LONDON, FROM, TO).block());

        assertThat(thrown).isInstanceOf(LogisticsException.class);
        assertThat(((LogisticsException) thrown).kind()).isEqualTo(Kind.UNAVAILABLE);
    }

    @Test
    void openMeteosOwnReasonForRefusingTheRequestIsKept() {
        stub(400, """
                {"error":true,"reason":"Cannot initialize WeatherVariable from invalid String value wind_speed_90m"}""");

        Throwable thrown = catchThrowable(() -> client().hourly(LONDON, FROM, TO).block());

        assertThat(thrown).isInstanceOf(LogisticsException.class);
        assertThat(thrown).hasMessageContaining("wind_speed_90m");
    }
}
