package com.cinescout.logistics.tides;

import java.util.EnumMap;
import java.util.Map;

/**
 * The harmonic constants for one place: its mean water level and, for each constituent, how far
 * the water swings and when in that constituent's cycle the swing peaks.
 *
 * <p>These are a property of the coastline, not of the sky, so they have to be measured or
 * supplied; {@link TideAnalysis} derives them from a record of past water levels. Heights are
 * metres above whatever datum the record used, and phases are degrees.
 *
 * <p><strong>No real port's constants ship with CineScout.</strong> The worked example in
 * {@code docs/tides} is synthetic and says so.
 */
public record TideStation(double meanLevelMetres, Map<Constituent, Harmonic> harmonics) {

    public TideStation {
        if (harmonics == null || harmonics.isEmpty()) {
            throw new IllegalArgumentException("a station needs at least one constituent");
        }
        harmonics = Map.copyOf(harmonics);
    }

    /** One constituent's contribution: its amplitude in metres and its phase lag g in degrees. */
    public record Harmonic(double amplitudeMetres, double phaseDegrees) {

        public Harmonic {
            if (amplitudeMetres < 0) {
                throw new IllegalArgumentException("amplitude cannot be negative: " + amplitudeMetres);
            }
        }
    }

    /** Half the spring range, near enough: the sum of every amplitude is the largest swing possible. */
    public double largestSwingMetres() {
        double sum = 0;
        for (Harmonic h : harmonics.values()) {
            sum += h.amplitudeMetres();
        }
        return sum;
    }

    /** A station holding only the constituents given, dropping any this engine does not know. */
    public static TideStation of(double meanLevelMetres, Map<Constituent, Harmonic> harmonics) {
        return new TideStation(meanLevelMetres, new EnumMap<>(harmonics));
    }
}
