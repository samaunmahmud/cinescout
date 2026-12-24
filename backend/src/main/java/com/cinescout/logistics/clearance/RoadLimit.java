package com.cinescout.logistics.clearance;

import java.util.Locale;

/**
 * One height, width or weight limit as OpenStreetMap actually records it.
 *
 * <p>The values in the wild are messy. The tagging guide allows {@code 3.8}, {@code 3.8 m} and
 * {@code 12'6"}, and lists {@code 3.8m}, {@code 0,6} and {@code 7 ft} as mistakes — all of which
 * are in the data anyway. Alongside the numbers sit words: {@code default} and {@code none} mean
 * "no sign, the national limit applies", while {@code below_default} means "lower than the national
 * limit, and nobody has written down by how much".
 *
 * <p>So a value parses into one of four things, and the difference between the last two is the
 * whole point of this class. A limit that cannot be read is not the same as no limit. Dropping a
 * value because the parser did not recognise it is how a truck ends up under a bridge it does not
 * fit, so anything unreadable is kept and reported as unknown.
 *
 * <p>Pure parsing: no Spring, no network.
 */
public record RoadLimit(Kind kind, double value, String raw) {

    public enum Kind {
        /** A number was given, in {@link #value}: metres for height and width, tonnes for weight. */
        MEASURED,
        /** No sign; the national limit applies. For height in the UK that means at least 4.95 m. */
        NATIONAL,
        /** Signed as lower than the national limit, but the figure itself is not recorded. */
        LOWER_UNKNOWN,
        /** Something is tagged here and this code could not read it. Reported, never dropped. */
        UNREADABLE
    }

    private static final double METRES_PER_FOOT = 0.3048;
    private static final double METRES_PER_INCH = 0.0254;
    private static final double TONNES_PER_SHORT_TON = 0.90718474;
    private static final double TONNES_PER_POUND = 0.00045359237;
    private static final double TONNES_PER_KILOGRAM = 0.001;

    /** Parses a {@code maxheight} or {@code maxwidth} value into metres. */
    public static RoadLimit length(String raw) {
        return parse(raw, true);
    }

    /** Parses a {@code maxweight} value into tonnes. */
    public static RoadLimit weight(String raw) {
        return parse(raw, false);
    }

    private static RoadLimit parse(String raw, boolean length) {
        if (raw == null || raw.isBlank()) {
            return new RoadLimit(Kind.UNREADABLE, 0, raw == null ? "" : raw);
        }
        String text = raw.trim();
        String word = text.toLowerCase(Locale.ROOT);
        // "none" is meant as "no sign here", the same as "default" — not "no limit exists".
        if (word.equals("default") || word.equals("none") || word.equals("no_sign") || word.equals("unsigned")) {
            return new RoadLimit(Kind.NATIONAL, 0, text);
        }
        if (word.equals("below_default")) {
            return new RoadLimit(Kind.LOWER_UNKNOWN, 0, text);
        }
        // "no_indications" says nobody knows, which is exactly what unreadable reports.
        if (word.equals("no_indications")) {
            return new RoadLimit(Kind.UNREADABLE, 0, text);
        }
        // Several values separated by a semicolon: the tagging guide forbids it, and taking any one
        // of them would be a guess about which applies, so it goes back as unreadable.
        if (text.contains(";")) {
            return new RoadLimit(Kind.UNREADABLE, 0, text);
        }
        Double metresOrTonnes = length ? metres(text) : tonnes(text);
        return metresOrTonnes == null || metresOrTonnes <= 0 || !Double.isFinite(metresOrTonnes)
                ? new RoadLimit(Kind.UNREADABLE, 0, text)
                : new RoadLimit(Kind.MEASURED, metresOrTonnes, text);
    }

    private static Double metres(String text) {
        String value = text.replace(',', '.').trim();
        // Feet and inches: 12'6", 12' 6", 12'. The inches are optional in the data even though the
        // guide asks for them.
        java.util.regex.Matcher imperial = java.util.regex.Pattern
                .compile("^(\\d+(?:\\.\\d+)?)\\s*(?:'|ft|feet)\\s*(?:(\\d+(?:\\.\\d+)?)\\s*(?:\"|''|in|inch|inches)?)?$")
                .matcher(value);
        if (imperial.matches()) {
            double feet = Double.parseDouble(imperial.group(1));
            double inches = imperial.group(2) == null ? 0 : Double.parseDouble(imperial.group(2));
            return feet * METRES_PER_FOOT + inches * METRES_PER_INCH;
        }
        java.util.regex.Matcher inchesOnly = java.util.regex.Pattern
                .compile("^(\\d+(?:\\.\\d+)?)\\s*(?:\"|in|inch|inches)$").matcher(value);
        if (inchesOnly.matches()) {
            return Double.parseDouble(inchesOnly.group(1)) * METRES_PER_INCH;
        }
        java.util.regex.Matcher metric = java.util.regex.Pattern
                .compile("^(\\d+(?:\\.\\d+)?)\\s*(m|metre|metres|meter|meters|cm)?$").matcher(value);
        if (!metric.matches()) {
            return null;
        }
        double number = Double.parseDouble(metric.group(1));
        return "cm".equals(metric.group(2)) ? number / 100 : number;
    }

    private static Double tonnes(String text) {
        String value = text.replace(',', '.').trim();
        // The documented units only. A bare "ton" is deliberately not among them: a short ton and
        // a long ton differ by a tenth, and picking one would be a guess on the side that lets a
        // heavier truck through.
        java.util.regex.Matcher metric = java.util.regex.Pattern
                .compile("^(\\d+(?:\\.\\d+)?)\\s*(t|tonne|tonnes|kg|lbs|lb|st)?$").matcher(value);
        if (!metric.matches()) {
            return null;
        }
        double number = Double.parseDouble(metric.group(1));
        String unit = metric.group(2) == null ? "t" : metric.group(2);
        return switch (unit) {
            case "kg" -> number * TONNES_PER_KILOGRAM;
            case "lbs", "lb" -> number * TONNES_PER_POUND;
            case "st" -> number * TONNES_PER_SHORT_TON;
            default -> number;
        };
    }

    /** True when this limit carries a figure that can be compared with a vehicle. */
    public boolean measured() {
        return kind == Kind.MEASURED;
    }
}
