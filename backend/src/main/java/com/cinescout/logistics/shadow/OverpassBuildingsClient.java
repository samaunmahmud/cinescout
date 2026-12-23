package com.cinescout.logistics.shadow;

import com.cinescout.logistics.GeoPoint;
import com.cinescout.logistics.LogisticsException;
import com.cinescout.logistics.LogisticsException.Kind;
import com.cinescout.logistics.ProviderHttp;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The buildings around a venue, from OpenStreetMap through the Overpass API, so their shadows can be worked
 * out. Only those that say how tall they are, in a height tag or a number of floors, are of any use: one
 * without either cannot cast a shadow we can measure, and guessing a height would invent the answer.
 *
 * <p>This is a second query, next to the one that finds the places around the venue. They ask for different
 * things in different shapes, and the server answers them at the same time.
 */
public class OverpassBuildingsClient implements BuildingsClient {

    private static final String SERVICE = "Overpass";
    /** A failure this soon after asking is the server turning the query away, not failing to answer it. */
    private static final Duration TURNED_AWAY_WITHIN = Duration.ofSeconds(3);

    private final WebClient overpass;
    private final OverpassShadowProperties props;

    public OverpassBuildingsClient(WebClient overpass, OverpassShadowProperties props) {
        this.overpass = overpass;
        this.props = props;
    }

    @Override
    public Mono<List<Building>> around(GeoPoint point) {
        return Mono.defer(() -> {
            long started = System.nanoTime();
            return query(point).onErrorResume(LogisticsException.class, error -> {
                boolean turnedAway = error.isRetryable()
                        && Duration.ofNanos(System.nanoTime() - started).compareTo(TURNED_AWAY_WITHIN) < 0;
                return turnedAway ? Mono.delay(props.retryPause()).then(query(point)) : Mono.error(error);
            });
        });
    }

    @Override
    public int radiusMeters() {
        return props.radius();
    }

    @Override
    public String attribution() {
        return "Map data © OpenStreetMap contributors (ODbL)";
    }

    /** Ways tagged as a building or a building part, with their outlines. */
    static String query(GeoPoint point, int serverTimeoutSeconds, int radius) {
        String at = ProviderHttp.coordinate(point.latitude()) + "," + ProviderHttp.coordinate(point.longitude());
        return "[out:json][timeout:" + serverTimeoutSeconds + "];\n(\n"
                + "  way[\"building\"](around:" + radius + "," + at + ");\n"
                + "  way[\"building:part\"](around:" + radius + "," + at + ");\n"
                + ");\nout tags geom qt;\n";
    }

    private Mono<List<Building>> query(GeoPoint point) {
        Mono<List<Building>> call = Mono.defer(() -> overpass.post()
                        .uri("/api/interpreter")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .body(BodyInserters.fromFormData("data", query(point, props.serverTimeoutSeconds(), props.radius())))
                        .retrieve()
                        .onStatus(HttpStatusCode::isError,
                                response -> Mono.just(LogisticsException.forStatus(SERVICE, response.statusCode().value())))
                        .bodyToMono(Response.class))
                .switchIfEmpty(Mono.error(() -> new LogisticsException(Kind.UNAVAILABLE, SERVICE + " returned an empty response")))
                .map(OverpassBuildingsClient::toBuildings);
        return ProviderHttp.guardTransport(call, SERVICE, props.timeout());
    }

    private static List<Building> toBuildings(Response response) {
        if (response.remark() != null && response.remark().toLowerCase(Locale.ROOT).contains("error")) {
            throw new LogisticsException(Kind.UNAVAILABLE, SERVICE + " could not finish the query: " + response.remark());
        }
        List<Building> buildings = new ArrayList<>();
        if (response.elements() == null) {
            return buildings;
        }
        for (Element element : response.elements()) {
            Building building = toBuilding(element);
            if (building != null) {
                buildings.add(building);
            }
        }
        return buildings;
    }

    /** Null when the element has no usable outline, or nothing that says how tall it is. */
    private static Building toBuilding(Element element) {
        Map<String, String> tags = element.tags();
        Double top = BuildingHeights.topMeters(tags);
        if (top == null || element.geometry() == null || element.geometry().size() < 3) {
            return null;
        }
        List<GeoPoint> outline = new ArrayList<>();
        for (LatLon vertex : element.geometry()) {
            if (vertex == null || vertex.lat() == null || vertex.lon() == null) {
                return null; // a gap in the outline: we cannot say where its walls are
            }
            try {
                outline.add(new GeoPoint(vertex.lat(), vertex.lon()));
            } catch (IllegalArgumentException outOfRange) {
                return null;
            }
        }
        String name = tags == null ? null : tags.get("name");
        double bottom = BuildingHeights.bottomMeters(tags);
        return new Building(name == null || name.isBlank() ? null : name.strip(), outline, top,
                Math.min(bottom, top), BuildingHeights.estimated(tags));
    }

    // --- wire format ---------------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Response(List<Element> elements, String remark) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Element(String type, List<LatLon> geometry, Map<String, String> tags) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record LatLon(Double lat, Double lon) {
    }
}
