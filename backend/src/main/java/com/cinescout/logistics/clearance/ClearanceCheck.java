package com.cinescout.logistics.clearance;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Whether the unit's vehicles fit along a route the app has already planned.
 *
 * <p>CineScout works out the drive between two venues with OSRM's <em>car</em> profile, which is
 * the right answer for a producer in a hatchback and the wrong one for a 4-metre grip truck. That
 * is the mismatch behind most bridge strikes: the route came from a tool that did not know the
 * vehicle's height. The app was quietly handing out exactly that kind of route, with a drive time
 * beside it, so this checks its own output rather than leaving the gap for somebody to find at
 * 6 a.m. with a lighting truck wedged under a railway bridge.
 *
 * <p>Three rules decide a verdict, and the reasoning behind each is worth keeping.
 *
 * <p><b>A signed limit is the number to obey, with nothing added.</b> Network Rail's protocol for
 * signing bridges says the signed height already allows a margin for suspension bounce. Taking
 * another margin off it here would second-guess the sign and turn passable routes into blocked
 * ones, which trains people to ignore the warnings.
 *
 * <p><b>The margin belongs on the vehicle instead.</b> The Construction and Use Regulations let the
 * notice in the cab read up to 150 mm above the vehicle's true travelling height, so a truck
 * declared at 4.00 m may stand anywhere up to that. Within 150 mm of a limit is therefore reported
 * as a close call to go and check, not as a pass.
 *
 * <p><b>Unknown is reported, never dropped.</b> A tag this code cannot read, and a bridge tagged
 * only as lower than the national limit, both come back as unknown. Silence would read as clear.
 *
 * <p>What this cannot do matters as much. OpenStreetMap having no restriction on a road is not
 * evidence that the road is clear: it is evidence that nobody has surveyed it. The verdicts say so
 * rather than presenting an empty result as a pass.
 *
 * <p>Pure comparison: no Spring, no network.
 */
public final class ClearanceCheck {

    /**
     * How far above a stated vehicle height the cab notice may legally read, in metres. The
     * Road Vehicles (Construction and Use) Regulations 1986 require the notice to be not less than
     * the travelling height and not more than 150 mm above it, so a figure given to this code can
     * be that much optimistic.
     */
    public static final double DECLARED_HEIGHT_TOLERANCE = 0.15;

    /**
     * The clearance a UK bridge may have without being signed, in metres. Bridges below 16 feet
     * 3 inches are signed, so an unsigned one says nothing about anything taller than this — and
     * nothing at all outside the UK.
     */
    public static final double UK_UNSIGNED_HEADROOM = 4.95;

    private ClearanceCheck() {
    }

    public enum Verdict {
        /** The limit is below the vehicle. The route does not work and needs another way round. */
        BLOCKED,
        /** Within the margin the declared height itself may be out by. Measure before the day. */
        TIGHT,
        /** A limit is recorded here but not in a form that can be compared. Go and look. */
        UNKNOWN,
        /** The limit is recorded, readable, and the vehicle passes it with room to spare. */
        CLEAR
    }

    /** One restriction on the route, as found. */
    public record Restriction(long osmId, String road, Sort sort, RoadLimit limit, boolean physical,
                              double latitude, double longitude) {
    }

    public enum Sort { HEIGHT, WIDTH, WEIGHT }

    /** What a restriction means for one convoy. */
    public record Finding(Restriction restriction, Convoy convoy, Verdict verdict, double spareMetresOrTonnes,
                          String summary) {
    }

    /**
     * Everything found along one move, worst first.
     *
     * @param toCheck how many of them somebody has to go and look at, whether because the tag could
     *                not be read, because it carries no figure, or because "no sign" is not a
     *                promise for a vehicle this tall
     */
    public record Clearance(Verdict verdict, List<Finding> findings, int restrictionsFound, int toCheck,
                            String summary) {
    }

    /**
     * Checks every restriction against every vehicle and keeps the worst verdict per restriction.
     *
     * @param restrictions what was found along the route, in route order
     * @param convoy       the vehicles the unit is moving
     */
    public static Clearance check(List<Restriction> restrictions, List<Convoy> convoy) {
        List<Convoy> vehicles = convoy == null || convoy.isEmpty() ? Convoy.standard() : convoy;
        List<Finding> findings = new ArrayList<>();
        int toCheck = 0;
        for (Restriction restriction : restrictions) {
            Finding worst = null;
            for (Convoy vehicle : vehicles) {
                Finding finding = judge(restriction, vehicle);
                if (worst == null || finding.verdict().ordinal() < worst.verdict().ordinal()) {
                    worst = finding;
                }
            }
            if (worst == null) {
                continue;
            }
            if (worst.verdict() == Verdict.UNKNOWN) {
                toCheck++;
            }
            findings.add(worst);
        }
        findings.sort(Comparator.<Finding>comparingInt(f -> f.verdict().ordinal())
                .thenComparingDouble(Finding::spareMetresOrTonnes));
        Verdict overall = findings.isEmpty() ? Verdict.UNKNOWN : findings.getFirst().verdict();
        return new Clearance(overall, List.copyOf(findings), restrictions.size(), toCheck,
                summarise(overall, findings, restrictions.size(), vehicles));
    }

    private static Finding judge(Restriction restriction, Convoy vehicle) {
        double needs = switch (restriction.sort()) {
            case HEIGHT -> vehicle.heightMetres();
            case WIDTH -> vehicle.widthMetres();
            case WEIGHT -> vehicle.weightTonnes();
        };
        RoadLimit limit = restriction.limit();
        if (limit.kind() == RoadLimit.Kind.NATIONAL) {
            // No sign, so the national limit applies. For height that is headroom this code can
            // vouch for only in the UK, and only up to 4.95 m.
            boolean safe = restriction.sort() != Sort.HEIGHT || needs + DECLARED_HEIGHT_TOLERANCE <= UK_UNSIGNED_HEADROOM;
            return new Finding(restriction, vehicle, safe ? Verdict.CLEAR : Verdict.UNKNOWN, 0,
                    safe ? "No limit is signed here." : "No limit is signed, and an unsigned bridge only"
                            + " promises " + metres(UK_UNSIGNED_HEADROOM) + " in the UK.");
        }
        if (!limit.measured()) {
            return new Finding(restriction, vehicle, Verdict.UNKNOWN, 0, unknownWhy(restriction, limit));
        }
        double spare = limit.value() - needs;
        double margin = restriction.sort() == Sort.WEIGHT ? 0 : DECLARED_HEIGHT_TOLERANCE;
        // Strictly less: a 7.5-tonne truck on a 7.5-tonne limit is allowed, not a close call, and
        // for height the margin is exactly how much a declared figure may already be out by.
        Verdict verdict = spare < 0 ? Verdict.BLOCKED : spare < margin ? Verdict.TIGHT : Verdict.CLEAR;
        return new Finding(restriction, vehicle, verdict, spare, explain(restriction, vehicle, verdict, spare));
    }

    private static String unknownWhy(Restriction restriction, RoadLimit limit) {
        if (limit.kind() == RoadLimit.Kind.LOWER_UNKNOWN) {
            return "Tagged as lower than the national limit, with no figure given. Measure it.";
        }
        return "The limit here is recorded as \"" + limit.raw() + "\", which this cannot read. Go and look.";
    }

    private static String explain(Restriction restriction, Convoy vehicle, Verdict verdict, double spare) {
        String what = restriction.sort() == Sort.WEIGHT ? "weighs" : restriction.sort() == Sort.WIDTH ? "is" : "stands";
        String size = restriction.sort() == Sort.WEIGHT
                ? tonnes(vehicle.weightTonnes())
                : metres(restriction.sort() == Sort.WIDTH ? vehicle.widthMetres() : vehicle.heightMetres());
        String limit = restriction.sort() == Sort.WEIGHT ? tonnes(restriction.limit().value()) : metres(restriction.limit().value());
        String where = restriction.road() == null || restriction.road().isBlank() ? "here" : "on " + restriction.road();
        return switch (verdict) {
            case BLOCKED -> "The " + vehicle.name() + " " + what + " " + size + " and the limit " + where
                    + " is " + limit + ". It does not fit.";
            case TIGHT -> "The " + vehicle.name() + " " + what + " " + size + " against a limit of " + limit
                    + " " + where + " — " + (spare < 0.005 ? "nothing" : centimetres(spare)) + " in it. A cab"
                    + " notice may read up to 15 cm over the real height, so measure before the day.";
            default -> spare < 0.05 && restriction.sort() == Sort.WEIGHT
                    ? "The " + vehicle.name() + " is exactly at the " + limit + " limit " + where + "."
                    : "The " + vehicle.name() + " clears the " + limit + " limit " + where + " by "
                            + (restriction.sort() == Sort.WEIGHT ? tonnes(spare) : centimetres(spare)) + ".";
        };
    }

    private static String summarise(Verdict overall, List<Finding> findings, int found, List<Convoy> vehicles) {
        if (found == 0) {
            return "No height, width or weight limit is recorded along this route. That is not the same"
                    + " as none being there: OpenStreetMap has only what somebody has surveyed, so a"
                    + " driver still has to read the signs.";
        }
        long blocked = findings.stream().filter(f -> f.verdict() == Verdict.BLOCKED).count();
        long tight = findings.stream().filter(f -> f.verdict() == Verdict.TIGHT).count();
        long unknown = findings.stream().filter(f -> f.verdict() == Verdict.UNKNOWN).count();
        Convoy tallest = Convoy.tallest(vehicles);
        return switch (overall) {
            case BLOCKED -> blocked + (blocked == 1 ? " limit on this route stops" : " limits on this route stop")
                    + " the " + tallest.name() + ". The unit needs another way round.";
            case TIGHT -> tight + (tight == 1 ? " limit is" : " limits are") + " close enough to the "
                    + tallest.name() + " to be worth measuring.";
            case UNKNOWN -> unknown + (unknown == 1 ? " limit is" : " limits are")
                    + " recorded here without a figure this can check. Somebody has to look.";
            case CLEAR -> "All " + found + (found == 1 ? " recorded limit clears" : " recorded limits clear")
                    + " the " + tallest.name() + ", on the data OpenStreetMap holds.";
        };
    }

    private static String metres(double value) {
        return String.format(Locale.UK, "%.2f m", value);
    }

    private static String centimetres(double value) {
        return String.format(Locale.UK, "%.0f cm", value * 100);
    }

    private static String tonnes(double value) {
        return String.format(Locale.UK, "%.1f t", value);
    }
}
