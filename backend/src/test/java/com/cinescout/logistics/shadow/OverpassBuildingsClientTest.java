package com.cinescout.logistics.shadow;

import com.cinescout.logistics.GeoPoint;
import com.cinescout.logistics.LogisticsException;
import com.cinescout.logistics.ProviderHttp;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.web.reactive.function.client.WebClient;

import java.time.Duration;
import java.util.List;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

/** Element shapes follow a real Overpass answer for {@code way["building"]} with {@code out tags geom}. */
class OverpassBuildingsClientTest {

    private static final GeoPoint ORIGIN = new GeoPoint(51.5074, -0.1278);
    private static final String INTERPRETER = "/api/interpreter";

    @RegisterExtension
    static WireMockExtension api = WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    private OverpassBuildingsClient client() {
        Duration timeout = Duration.ofSeconds(5);
        return new OverpassBuildingsClient(
                ProviderHttp.webClient(WebClient.builder(), api.baseUrl(), timeout, "CineScout-test"),
                new OverpassShadowProperties(true, 200, 25, timeout, Duration.ofMillis(10), api.baseUrl()));
    }

    private void stub(int status, String body) {
        api.stubFor(post(urlEqualTo(INTERPRETER)).willReturn(aResponse()
                .withStatus(status).withHeader("Content-Type", "application/json").withBody(body)));
    }

    private static String outline(String tags) {
        return """
                {"type":"way","id":1,"geometry":[{"lat":51.5070,"lon":-0.1278},{"lat":51.5070,"lon":-0.1274},
                {"lat":51.5072,"lon":-0.1274},{"lat":51.5072,"lon":-0.1278},{"lat":51.5070,"lon":-0.1278}],
                "tags":%s}""".formatted(tags);
    }

    @Test
    void readsAnOutlineAndItsHeight() {
        stub(200, "{\"elements\":[" + outline("""
                {"building":"yes","name":"Hanover House","height":"30"}""") + "]}");

        List<Building> buildings = client().around(ORIGIN).block();

        assertThat(buildings).hasSize(1);
        Building building = buildings.getFirst();
        assertThat(building.name()).isEqualTo("Hanover House");
        assertThat(building.heightMeters()).isEqualTo(30);
        assertThat(building.minHeightMeters()).isZero();
        assertThat(building.heightEstimated()).isFalse();
        assertThat(building.outline()).hasSize(5).first().isEqualTo(new GeoPoint(51.5070, -0.1278));

        api.verify(postRequestedFor(urlEqualTo(INTERPRETER))
                .withRequestBody(containing("way%5B%22building%22%5D%28around%3A200")));
    }

    @Test
    void worksOutAHeightFromTheFloorsAndSaysThatItDid() {
        stub(200, "{\"elements\":[" + outline("""
                {"building":"residential","building:levels":"5"}""") + "]}");

        List<Building> buildings = client().around(ORIGIN).block();

        assertThat(buildings).singleElement().satisfies(building -> {
            assertThat(building.heightMeters()).isEqualTo(15);
            assertThat(building.heightEstimated()).isTrue();
            assertThat(building.name()).isNull();
            assertThat(building.label()).isEqualTo("an unnamed building");
        });
    }

    @Test
    void leavesOutWhatCannotCastAShadowWeCanMeasure() {
        stub(200, "{\"elements\":["
                + outline("{\"building\":\"yes\"}") + ","                       // no height at all
                + outline("{\"building\":\"yes\",\"height\":\"tall\"}") + ","    // not a number
                + """
                {"type":"way","id":9,"geometry":[{"lat":51.5070,"lon":-0.1278}],"tags":{"building":"yes","height":"30"}}"""
                + "]}");

        assertThat(client().around(ORIGIN).block()).isEmpty();
    }

    @Test
    void aQueryTheServerCouldNotFinishIsNotAnEmptyStreet() {
        stub(200, """
                {"elements":[],"remark":"runtime error: Query timed out in \\"query\\" at line 3 after 25 seconds."}""");

        Throwable thrown = catchThrowable(() -> client().around(ORIGIN).block());

        assertThat(thrown).isInstanceOf(LogisticsException.class)
                .hasMessageContaining("could not finish the query");
    }

    @Test
    void sectionTurnedOffMakesNoQueryAtAll() {
        BuildingsClient off = new ShadowConfig.NoBuildings(200);

        assertThat(off.around(ORIGIN).block()).isEmpty();
        assertThat(off.radiusMeters()).isEqualTo(200);
        assertThat(off.attribution()).isEmpty();
        api.verify(0, postRequestedFor(urlEqualTo(INTERPRETER)));
    }
}
