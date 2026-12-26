package com.cinescout.logistics.shadow;

import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads how tall a building is from its OpenStreetMap tags.
 *
 * <p>{@code height} is in metres unless it says otherwise, and feet and inches are written {@code 7'4"}
 * (<a href="https://wiki.openstreetmap.org/wiki/Key:height">Key:height</a>). Where no height is tagged,
 * {@code building:levels} is multiplied by 3 metres a floor, the figure the wiki gives for 3D rendering
 * when heights are missing (<a href="https://wiki.openstreetmap.org/wiki/Key:building:levels">Key:building:levels</a>).
 */
final class BuildingHeights {

    /** Metres per floor when only the number of floors is known. */
    static final double METRES_PER_LEVEL = 3;
    static final double METRES_PER_FOOT = 0.3048;

    /** Taller than any building on earth: a value above this is a tagging mistake, not a tower. */
    private static final double TOO_TALL_METRES = 1000;

    private static final Pattern FEET_AND_INCHES = Pattern.compile("^(\\d+(?:\\.\\d+)?)'(?:(\\d+(?:\\.\\d+)?)\")?$");
    private static final Pattern WITH_UNIT = Pattern.compile("^(-?\\d+(?:\\.\\d+)?)\\s*([a-zA-Z']*)$");

    private BuildingHeights() {
    }

    /** The top of the building in metres, or null when the tags do not say and cannot imply it. */
    static Double topMeters(Map<String, String> tags) {
        Double height = length(tag(tags, "height", "building:height"));
        if (height != null) {
            return height;
        }
        Double levels = number(tag(tags, "building:levels", "levels"));
        return levels == null || levels <= 0 ? null : levels * METRES_PER_LEVEL;
    }

    /** Where the structure starts above the ground: a bridge or an overhang. Zero when it stands on it. */
    static double bottomMeters(Map<String, String> tags) {
        Double min = length(tag(tags, "min_height", "building:min_height"));
        if (min != null && min > 0) {
            return min;
        }
        Double minLevel = number(tag(tags, "building:min_level"));
        return minLevel == null || minLevel <= 0 ? 0 : minLevel * METRES_PER_LEVEL;
    }

    /** True when the height had to be worked out from the number of floors. */
    static boolean estimated(Map<String, String> tags) {
        return length(tag(tags, "height", "building:height")) == null;
    }

    private static String tag(Map<String, String> tags, String... keys) {
        if (tags == null) {
            return null;
        }
        for (String key : keys) {
            String value = tags.get(key);
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return null;
    }

    /** A length in metres: "25", "25 m", "82 ft", "7'4\"". Null when it is not a length we understand. */
    static Double length(String value) {
        if (value == null) {
            return null;
        }
        Matcher feet = FEET_AND_INCHES.matcher(value);
        if (feet.matches()) {
            double inches = feet.group(2) == null ? 0 : Double.parseDouble(feet.group(2));
            return sane((Double.parseDouble(feet.group(1)) + inches / 12) * METRES_PER_FOOT);
        }
        Matcher withUnit = WITH_UNIT.matcher(value);
        if (!withUnit.matches()) {
            return null;
        }
        double amount = Double.parseDouble(withUnit.group(1));
        return sane(switch (withUnit.group(2).toLowerCase(Locale.ROOT)) {
            case "", "m" -> amount;
            case "ft", "feet", "'" -> amount * METRES_PER_FOOT;
            case "km" -> amount * 1000;
            case "cm" -> amount / 100;
            default -> Double.NaN;
        });
    }

    private static Double number(String value) {
        if (value == null) {
            return null;
        }
        try {
            return Double.parseDouble(value.trim());
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }

    private static Double sane(double meters) {
        return Double.isNaN(meters) || meters <= 0 || meters > TOO_TALL_METRES ? null : meters;
    }
}
