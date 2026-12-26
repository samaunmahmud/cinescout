package com.cinescout.logistics.tides;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Reads {@code docs/tides/worked-example.json}, the fixture written by
 * {@code tools/tide_reference.py}.
 *
 * <p>The fixture lives outside the Maven module on purpose, so the Java tests, the Python reference
 * and anyone reading the repository all hold the same single copy and there is nothing to drift.
 * Its constants are synthetic and are not any real port; see the {@code comment} field in the file.
 */
final class WorkedExample {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final JsonNode root;

    private WorkedExample(JsonNode root) {
        this.root = root;
    }

    static WorkedExample load() {
        Path path = repositoryRoot().resolve("docs/tides/worked-example.json");
        if (!Files.exists(path)) {
            throw new IllegalStateException("fixture missing: " + path.toAbsolutePath());
        }
        try {
            return new WorkedExample(MAPPER.readTree(Files.readString(path)));
        } catch (IOException e) {
            throw new IllegalStateException("could not read " + path, e);
        }
    }

    /** Walks up from the module until the docs directory appears, so it works from either. */
    private static Path repositoryRoot() {
        Path here = Path.of("").toAbsolutePath();
        for (Path candidate = here; candidate != null; candidate = candidate.getParent()) {
            if (Files.isDirectory(candidate.resolve("docs/tides"))) {
                return candidate;
            }
        }
        throw new IllegalStateException("no docs/tides above " + here);
    }

    TideStation station() {
        Map<Constituent, TideStation.Harmonic> harmonics = new EnumMap<>(Constituent.class);
        for (JsonNode c : root.get("constituents")) {
            harmonics.put(Constituent.valueOf(c.get("name").asText()),
                    new TideStation.Harmonic(c.get("amplitudeMetres").asDouble(),
                            c.get("phaseDegrees").asDouble()));
        }
        return new TideStation(root.get("meanLevelMetres").asDouble(), harmonics);
    }

    /** The speed the Python reference computed for each constituent, degrees per hour. */
    Map<Constituent, Double> speeds() {
        Map<Constituent, Double> speeds = new EnumMap<>(Constituent.class);
        for (JsonNode c : root.get("constituents")) {
            speeds.put(Constituent.valueOf(c.get("name").asText()),
                    c.get("speedDegreesPerHour").asDouble());
        }
        return speeds;
    }

    Instant seriesStart() {
        return Instant.parse(root.get("series").get("startUtc").asText());
    }

    record Level(Instant at, double metres) {
    }

    List<Level> series() {
        List<Level> out = new ArrayList<>();
        for (JsonNode l : root.get("series").get("levels")) {
            out.add(new Level(Instant.parse(l.get("time").asText()), l.get("level").asDouble()));
        }
        return out;
    }

    List<TideExtreme> extremes() {
        List<TideExtreme> out = new ArrayList<>();
        for (JsonNode e : root.get("extrema")) {
            out.add(new TideExtreme(
                    TideExtreme.Kind.valueOf(e.get("kind").asText().toUpperCase()),
                    Instant.parse(e.get("time").asText()),
                    e.get("level").asDouble()));
        }
        return out;
    }
}
