package com.cinescout.logistics.power;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Does the venue's supply carry the lamps? Worked out locally, like the solar maths: no service is called.
 *
 * <p>Both tech-recce checklists CineScout was built against put power first, and both say the same thing:
 * count the circuits, work out what the lamps draw, and decide before the day whether you need a generator.
 * This does that arithmetic and shows its working.
 *
 * <h2>The rule being applied</h2>
 *
 * <p>A load expected to run for three hours or more is a <em>continuous load</em> (NEC Article 100), which a
 * lighting setup on a shoot day plainly is. NEC 210.20(A) then asks for an overcurrent device rated at not
 * less than the non-continuous load plus <b>125% of the continuous load</b>. Turned around, that is the
 * familiar "80% rule": a breaker carrying a continuous load should see no more than 80% of its rating, because
 * 1 / 1.25 = 0.8. An assembly listed for operation at 100% of its rating is excepted, but that is a property
 * of the board, not something a production can assume, so this never applies the exception.
 *
 * <p>Sources, all read and agreeing on the above: <a
 * href="https://iaeimagazine.org/2016/may2016/100-vs-80-choosing-the-right-ocpd-solution/">IAEI Magazine,
 * "100% vs 80%: Choosing the right OCPD solution" (19 July 2016)</a>, <a
 * href="https://loomi.fyi/nec/continuous-load/">Loomi, "Continuous Load &amp; the 125% Rule" (updated 27 June
 * 2026)</a> and <a
 * href="https://www.jcrproductions.com/blogs/news/most-missed-nec-question-100-percent-rated-breaker">JCR
 * Productions, "100% Rated Breakers &amp; Continuous Loads: NEC 210.20(A)"</a>. The text of NFPA 70 itself is
 * copyrighted and was not read, so nothing here is quoted from it and the section numbers come from those three.
 *
 * <h2>What this is not</h2>
 *
 * <p>Outside North America the NEC does not apply. In the UK, BS 7671 governs, and this code has not read it,
 * so it claims nothing about it: for a 230 V supply the same 80% figure is applied as a <b>production margin of
 * our own</b>, not as a regulation, and the explanation says so. Either way the output is a planning estimate,
 * not a design: a qualified electrician makes any tie-in to a venue's supply, which is what the risk assessment
 * already says.
 */
public final class PowerCalculator {

    /**
     * The share of a breaker's rating a continuous load may use: 1 / 1.25 from NEC 210.20(A).
     * Applied to non-NEC territories too, as our own margin.
     */
    public static final double CONTINUOUS_SHARE = 0.8;

    /** NEC 210.20(A): the device must be sized at this multiple of the continuous load. */
    public static final double CONTINUOUS_MULTIPLIER = 1.25;

    /** Below this much headroom on the breakers, the answer is TIGHT rather than FITS. */
    static final double TIGHT_HEADROOM = 0.1;

    /** The voltage at which the NEC applies rather than our own margin. */
    private static final int NEC_VOLTS = 120;

    private PowerCalculator() {
    }

    /**
     * @param loads  what the production means to plug in; may be empty
     * @param supply what the venue says it has
     */
    public static PowerPlan plan(List<PowerLoad> loads, PowerSupply supply) {
        if (loads == null || supply == null) {
            throw new IllegalArgumentException("loads and supply are both needed");
        }

        int connectedWatts = loads.stream().mapToInt(PowerLoad::totalWatts).sum();
        int continuousWatts = loads.stream().filter(PowerLoad::continuous).mapToInt(PowerLoad::totalWatts).sum();
        int nonContinuousWatts = connectedWatts - continuousWatts;

        // NEC 210.20(A), in watts, then in amps. Rounded up: you cannot order 23.4 amps of supply.
        double requiredWatts = nonContinuousWatts + CONTINUOUS_MULTIPLIER * continuousWatts;
        int requiredAmps = (int) Math.ceil(requiredWatts / supply.volts() - 1e-9);

        int availableAmps = supply.totalAmps();
        List<String> explanation = new ArrayList<>();
        explanation.add(describeLoad(connectedWatts, continuousWatts, nonContinuousWatts));
        explanation.add(describeRule(supply, nonContinuousWatts, continuousWatts, requiredAmps));

        if (supply.circuitCount() == 0) {
            explanation.add("No usable circuits were recorded for this venue, so the whole load has to come from a "
                    + "generator or another supply. Ask the owner what is on the board, and how much of it the "
                    + "production may use.");
            return new PowerPlan(PowerPlan.Verdict.NO_SUPPLY_RECORDED, connectedWatts, continuousWatts, requiredAmps,
                    0, 0, List.of(), continuousShortfall(connectedWatts, supply), explanation);
        }

        Packing packing = pack(loads, supply);
        int shortfallWatts = continuousShortfall(connectedWatts, supply);

        PowerPlan.Verdict verdict;
        if (!packing.unplaceable().isEmpty() || packing.tooManyCircuits() || shortfallWatts > 0
                || requiredAmps > availableAmps) {
            verdict = PowerPlan.Verdict.NEEDS_MORE_POWER;
            explanation.add(describeShortfall(shortfallWatts, requiredAmps, availableAmps, supply));
        } else {
            double headroom = 1 - (double) requiredAmps / availableAmps;
            verdict = headroom < TIGHT_HEADROOM ? PowerPlan.Verdict.TIGHT : PowerPlan.Verdict.FITS;
            explanation.add(describeFit(verdict, packing, supply, availableAmps, requiredAmps));
        }

        for (String name : packing.unplaceable()) {
            explanation.add("\"" + name + "\" draws more on its own than one " + supply.circuitAmps()
                    + " A circuit carries continuously, so it needs its own supply.");
        }

        return new PowerPlan(verdict, connectedWatts, continuousWatts, requiredAmps, availableAmps,
                packing.circuitsUsed(), packing.unplaceable(), shortfallWatts, explanation);
    }

    /** How much of the connected load the supply cannot carry continuously, or 0 if it carries all of it. */
    private static int continuousShortfall(int connectedWatts, PowerSupply supply) {
        int usable = (int) Math.floor(supply.totalAmps() * supply.volts() * CONTINUOUS_SHARE);
        return Math.max(0, connectedWatts - usable);
    }

    /**
     * Fit the loads onto circuits, biggest first, keeping each circuit within its continuous share.
     * First-fit-decreasing: not guaranteed optimal, but it never claims fewer circuits than will do, and the
     * crew would pack them the same way.
     */
    private static Packing pack(List<PowerLoad> loads, PowerSupply supply) {
        int perCircuit = (int) Math.floor(supply.wattsPerCircuit() * CONTINUOUS_SHARE);

        List<Integer> pieces = new ArrayList<>();
        List<String> unplaceable = new ArrayList<>();
        for (PowerLoad load : loads) {
            if (load.watts() > perCircuit) {
                unplaceable.add(load.name());
                continue;
            }
            for (int i = 0; i < load.quantity(); i++) {
                pieces.add(load.watts());
            }
        }
        pieces.sort(Comparator.reverseOrder());

        List<Integer> circuits = new ArrayList<>();
        for (int piece : pieces) {
            int placed = -1;
            for (int c = 0; c < circuits.size(); c++) {
                if (circuits.get(c) + piece <= perCircuit) {
                    placed = c;
                    break;
                }
            }
            if (placed >= 0) {
                circuits.set(placed, circuits.get(placed) + piece);
            } else {
                circuits.add(piece);
            }
        }

        return new Packing(circuits.size(), unplaceable, circuits.size() > supply.circuitCount());
    }

    private record Packing(int circuitsUsed, List<String> unplaceable, boolean tooManyCircuits) {
    }

    private static String describeLoad(int connected, int continuous, int nonContinuous) {
        if (connected == 0) {
            return "Nothing is on the load list yet, so there is nothing to work out.";
        }
        String base = "The list draws " + kw(connected) + " in total";
        if (continuous == 0) {
            return base + ", none of it running three hours or more.";
        }
        if (nonContinuous == 0) {
            return base + ", all of it running three hours or more.";
        }
        return base + ": " + kw(continuous) + " running three hours or more, " + kw(nonContinuous) + " not.";
    }

    private static String describeRule(PowerSupply supply, int nonContinuous, int continuous, int requiredAmps) {
        String sizing = "Sizing the supply at the non-continuous load plus 125% of the continuous load needs "
                + requiredAmps + " A at " + supply.volts() + " V";
        if (continuous == 0) {
            sizing = "With nothing running three hours or more, the load needs " + requiredAmps + " A at "
                    + supply.volts() + " V";
        }
        return sizing + ". " + (supply.volts() <= NEC_VOLTS
                ? "That is the NEC 210.20(A) rule for continuous loads, which is the same as keeping a breaker "
                + "at 80% of its rating."
                : "The NEC does not apply at " + supply.volts() + " V; the same 80% figure is used here as a "
                + "production margin, not as a regulation. Check it against the local wiring rules.");
    }

    private static String describeFit(PowerPlan.Verdict verdict, Packing packing, PowerSupply supply,
                                      int availableAmps, int requiredAmps) {
        String circuits = packing.circuitsUsed() + " of the " + supply.circuitCount() + " recorded "
                + (supply.circuitCount() == 1 ? "circuit" : "circuits");
        if (verdict == PowerPlan.Verdict.TIGHT) {
            return "It fits on " + circuits + ", but only just: " + requiredAmps + " A of the " + availableAmps
                    + " A on the board. One more lamp would not fit, and anything else already plugged in on "
                    + "those circuits eats the rest.";
        }
        return "It fits on " + circuits + ", using " + requiredAmps + " A of the " + availableAmps
                + " A on the board. Confirm the circuits are the production's alone: a circuit shared with "
                + "another tenant is not the capacity it looks like.";
    }

    private static String describeShortfall(int shortfallWatts, int requiredAmps, int availableAmps,
                                            PowerSupply supply) {
        if (shortfallWatts > 0) {
            return "The supply is short by " + kw(shortfallWatts) + ". Either cut the load, or bring a generator "
                    + "and give the supplier the figure in kilowatts: generators are sold in kVA and the "
                    + "conversion depends on the power factor of the kit, which this does not know.";
        }
        return "The load needs " + requiredAmps + " A but the board has " + availableAmps + " A, or it will not "
                + "pack onto the " + supply.circuitCount() + " recorded "
                + (supply.circuitCount() == 1 ? "circuit" : "circuits") + " without overloading one.";
    }

    /** "7.4 kW", or watts below a kilowatt. */
    static String kw(int watts) {
        if (watts < 1000) {
            return watts + " W";
        }
        return String.format(Locale.UK, "%.1f kW", watts / 1000.0);
    }
}
