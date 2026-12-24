package com.cinescout.logistics.clearance;

import java.util.List;

/**
 * The tallest, widest and heaviest things a unit puts on the road, and what the production says
 * they measure.
 *
 * <p>The heights below are the ones to beat on a small-to-middling UK shoot. They are the figures a
 * production manager would put on the movement order, not measurements CineScout has taken, so the
 * defaults are a starting point to be overridden, never a claim about anybody's actual vehicle.
 * The law puts that duty on the operator: a vehicle over 3 metres must carry a notice in the cab
 * giving its travelling height.
 */
public record Convoy(String name, double heightMetres, double widthMetres, double weightTonnes) {

    /** Camera, costume and sparks vans: the whole unit on a small shoot. */
    public static final Convoy VAN = new Convoy("3.5t van", 2.6, 2.2, 3.5);

    /** The usual grip and lighting truck, and the tallest thing most units own. */
    public static final Convoy TRUCK = new Convoy("7.5t truck", 4.0, 2.5, 7.5);

    /** A tail-lift artic on a bigger show, at the legal maximum for a UK articulated lorry. */
    public static final Convoy ARTIC = new Convoy("articulated lorry", 4.95, 2.55, 44);

    /** A double-decker unit base or a honeywagon, which is taller again than the grip truck. */
    public static final Convoy DOUBLE_DECKER = new Convoy("double-deck unit", 4.4, 2.55, 18);

    /** What a shoot is checked against when the production has not said. */
    public static List<Convoy> standard() {
        return List.of(VAN, TRUCK);
    }

    /** The tallest of several, which is the one that decides whether a route is usable. */
    public static Convoy tallest(List<Convoy> convoys) {
        return convoys.stream().max((a, b) -> Double.compare(a.heightMetres(), b.heightMetres())).orElse(VAN);
    }
}
