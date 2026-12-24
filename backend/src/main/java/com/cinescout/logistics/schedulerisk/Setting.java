package com.cinescout.logistics.schedulerisk;

import java.util.List;
import java.util.Locale;

/**
 * Whether a scene shoots outside, from the setting a script analysis produced.
 *
 * <p>There is no tick box for this anywhere in the app: the setting arrives as free text from the
 * scene analysis, which is the honest state of the data rather than a shortcut. So this reads it,
 * and — the important part — admits when it cannot.
 *
 * <p>A scene whose setting cannot be read is counted as exterior for the risk and listed
 * separately as an assumption. Of the two ways to be wrong, over-counting costs a producer some
 * contingency days they may not need; under-counting costs them the coverage they drop at the end
 * of a wet week. The first is a budget line and the second is the film. But the assumption is
 * named rather than buried, because a figure quietly inflated by guesses is not one anybody
 * should be budgeting against either.
 *
 * <p>Pure: no Spring, no network.
 */
public final class Setting {

    private Setting() {
    }

    public enum Kind {
        EXTERIOR,
        INTERIOR,
        /** The setting says nothing either way, or there is none. */
        UNKNOWN
    }

    /** Screenplay slug-line markers and the plain words that go with them. */
    private static final List<String> OUTSIDE = List.of(
            "ext.", "ext ", "exterior", "outdoor", "outside", "open air", "al fresco",
            "street", "road", "alley", "pavement", "sidewalk", "rooftop", "roof top",
            "park", "garden", "field", "farm", "moor", "woods", "forest", "clearing",
            "beach", "shore", "coast", "cliff", "harbour", "harbor", "quay", "pier", "dock",
            "car park", "parking lot", "courtyard", "square", "market", "bridge",
            "mountain", "desert", "lake", "river", "canal", "jetty", "stadium", "playground");

    private static final List<String> INSIDE = List.of(
            "int.", "int ", "interior", "indoor", "inside",
            "studio", "sound stage", "soundstage", "set build",
            "kitchen", "bedroom", "bathroom", "living room", "lounge", "hallway", "corridor",
            "office", "classroom", "warehouse", "basement", "cellar", "attic", "loft",
            "pub", "bar", "cafe", "café", "restaurant", "shop interior", "church", "hospital",
            "lift", "elevator", "car interior", "train carriage", "cabin");

    /**
     * Reads a setting.
     *
     * <p>Inside is checked before outside, because a slug line like "INT. BEACH HOUSE" names a
     * beach and shoots in a room — and that mistake runs one way far more often than the other.
     */
    public static Kind of(String settingType) {
        if (settingType == null || settingType.isBlank()) {
            return Kind.UNKNOWN;
        }
        String text = " " + settingType.toLowerCase(Locale.ROOT).trim() + " ";
        // A slug line naming both ("INT./EXT. CAR") shoots partly outside, so it counts as one.
        boolean bothMarked = text.contains("int./ext") || text.contains("ext./int")
                || text.contains("int/ext") || text.contains("ext/int");
        if (bothMarked) {
            return Kind.EXTERIOR;
        }
        if (INSIDE.stream().anyMatch(text::contains)) {
            return Kind.INTERIOR;
        }
        if (OUTSIDE.stream().anyMatch(text::contains)) {
            return Kind.EXTERIOR;
        }
        return Kind.UNKNOWN;
    }

    /** True when the weather can stop it: outside, or a setting nobody could read. */
    public static boolean weatherCanStopIt(String settingType) {
        return of(settingType) != Kind.INTERIOR;
    }

    /** True when it is counted as exterior only because the setting could not be read. */
    public static boolean assumed(String settingType) {
        return of(settingType) == Kind.UNKNOWN;
    }
}
