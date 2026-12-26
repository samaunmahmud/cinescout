package com.cinescout.logistics.clearance;

import com.cinescout.logistics.GeoPoint;
import com.cinescout.logistics.LogisticsException;
import com.cinescout.logistics.LogisticsException.Kind;
import com.cinescout.logistics.ProviderHttp;
import com.cinescout.logistics.clearance.ClearanceCheck.Restriction;
import com.cinescout.logistics.clearance.ClearanceCheck.Sort;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The height, width and weight limits along a route, from OpenStreetMap through Overpass.
 *
 * <p>Overpass's {@code around} filter takes a line as well as a point, so the route the app already
 * worked out becomes the query: every way carrying one of the tags within a corridor of the drive.
 * That is one request for a whole move, rather than one per junction.
 *
 * <p>Both the legal limit ({@code maxheight}) and the physical one ({@code maxheight:physical}) are
 * asked for. A sign tells a driver what is allowed; the structure decides what actually fits, and
 * on an arch bridge the two differ. Where a way carries both, the lower goes forward.
 */
public class OverpassRestrictionsClient implements RestrictionsClient {

    private static final String SERVICE = "Overpass";

    private final WebClient overpass;
    private final ClearanceProperties props;

    public OverpassRestrictionsClient(WebClient overpass, ClearanceProperties props) {
        this.overpass = overpass;
        this.props = props;
    }

    @Override
    public Mono<List<Restriction>> along(List<GeoPoint> route) {
        List<GeoPoint> line = thin(route, props.maxRoutePoints());
        if (line.size() < 2) {
            return Mono.just(List.of());
        }
        Mono<List<Restriction>> call = Mono.defer(() -> overpass.post()
                        .uri("/api/interpreter")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .body(BodyInserters.fromFormData("data", query(line, props.serverTimeoutSeconds(), props.corridor())))
                        .retrieve()
                        .onStatus(HttpStatusCode::isError,
                                response -> Mono.just(LogisticsException.forStatus(SERVICE, response.statusCode().value())))
                        .bodyToMono(Response.class))
                .switchIfEmpty(Mono.error(() -> new LogisticsException(Kind.UNAVAILABLE, SERVICE + " returned an empty response")))
                .map(OverpassRestrictionsClient::toRestrictions);
        return ProviderHttp.guardTransport(call, SERVICE, props.timeout());
    }

    /**
     * Every {@code n}th point, ends kept. A simplified route can still run to thousands of points
     * on a motorway drive, and the corridor is wider than the error dropping some introduces.
     */
    static List<GeoPoint> thin(List<GeoPoint> route, int most) {
        if (route == null || route.size() <= most) {
            return route == null ? List.of() : route;
        }
        int step = (int) Math.ceil((double) route.size() / most);
        List<GeoPoint> thinned = new ArrayList<>();
        for (int i = 0; i < route.size(); i += step) {
            thinned.add(route.get(i));
        }
        GeoPoint last = route.getLast();
        if (!thinned.getLast().equals(last)) {
            thinned.add(last);
        }
        return thinned;
    }

    static String query(List<GeoPoint> line, int serverTimeoutSeconds, int corridor) {
        StringBuilder points = new StringBuilder();
        for (GeoPoint point : line) {
            points.append(',').append(ProviderHttp.coordinate(point.latitude()))
                    .append(',').append(ProviderHttp.coordinate(point.longitude()));
        }
        String around = "(around:" + corridor + points + ")";
        return "[out:json][timeout:" + serverTimeoutSeconds + "];\n(\n"
                + "  way[\"maxheight\"]" + around + ";\n"
                + "  way[\"maxheight:physical\"]" + around + ";\n"
                + "  way[\"maxwidth\"]" + around + ";\n"
                + "  way[\"maxweight\"]" + around + ";\n"
                + ");\nout tags center qt;\n";
    }

    private static List<Restriction> toRestrictions(Response response) {
        if (response.remark() != null && response.remark().toLowerCase(Locale.ROOT).contains("error")) {
            throw new LogisticsException(Kind.UNAVAILABLE, SERVICE + " could not finish the query: " + response.remark());
        }
        List<Restriction> restrictions = new ArrayList<>();
        if (response.elements() == null) {
            return restrictions;
        }
        for (Element element : response.elements()) {
            Map<String, String> tags = element.tags();
            if (tags == null || element.center() == null
                    || element.center().lat() == null || element.center().lon() == null) {
                continue;
            }
            String road = tags.get("name") != null ? tags.get("name") : tags.get("ref");
            double lat = element.center().lat();
            double lon = element.center().lon();
            add(restrictions, element.id(), road, Sort.HEIGHT, lat, lon,
                    tags.get("maxheight"), tags.get("maxheight:physical"));
            add(restrictions, element.id(), road, Sort.WIDTH, lat, lon,
                    tags.get("maxwidth"), tags.get("maxwidth:physical"));
            add(restrictions, element.id(), road, Sort.WEIGHT, lat, lon,
                    tags.get("maxweight"), tags.get("maxweight:physical"));
        }
        return restrictions;
    }

    /** Keeps the lower of the signed and physical limits, and the physical one if only it reads. */
    private static void add(List<Restriction> into, long id, String road, Sort sort, double lat, double lon,
                            String signed, String physical) {
        if (signed == null && physical == null) {
            return;
        }
        RoadLimit signedLimit = signed == null ? null : parse(sort, signed);
        RoadLimit physicalLimit = physical == null ? null : parse(sort, physical);
        RoadLimit chosen;
        boolean isPhysical;
        if (signedLimit != null && physicalLimit != null && signedLimit.measured() && physicalLimit.measured()) {
            isPhysical = physicalLimit.value() < signedLimit.value();
            chosen = isPhysical ? physicalLimit : signedLimit;
        } else if (signedLimit != null && signedLimit.measured()) {
            chosen = signedLimit;
            isPhysical = false;
        } else if (physicalLimit != null && physicalLimit.measured()) {
            chosen = physicalLimit;
            isPhysical = true;
        } else {
            // Neither reads as a number. The signed value is the one a driver would see, so it is
            // the one to report — and reporting it is the point, since unknown is not clear.
            chosen = signedLimit != null ? signedLimit : physicalLimit;
            isPhysical = signedLimit == null;
        }
        try {
            into.add(new Restriction(id, road, sort, chosen, isPhysical, lat, lon));
        } catch (IllegalArgumentException offTheGlobe) {
            // A coordinate Overpass sent that is not a place: drop the element, not the query.
        }
    }

    private static RoadLimit parse(Sort sort, String raw) {
        return sort == Sort.WEIGHT ? RoadLimit.weight(raw) : RoadLimit.length(raw);
    }

    @Override
    public String attribution() {
        return "Map data © OpenStreetMap contributors (ODbL)";
    }

    // --- wire format ---------------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Response(List<Element> elements, String remark) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Element(long id, LatLon center, Map<String, String> tags) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record LatLon(Double lat, Double lon) {
    }
}
