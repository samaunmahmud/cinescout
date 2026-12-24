package com.cinescout.logistics.carbon;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What it costs the air to move the unit from one location to the next.
 *
 * <p>A production's carbon report usually has a hole in it exactly where the locations department
 * lives. Travel is the single largest line on most shoots and the one no tool fills in, so it
 * quietly defaults to zero while everything else — the generators, the hotel nights, the catering —
 * is counted to two decimal places. CineScout already knows the road distance between the day's
 * venues, which is the one number the calculation needs, so it can fill the hole rather than leave
 * it.
 *
 * <p>The factors are the UK Government's published greenhouse-gas conversion factors (DESNZ/DEFRA,
 * 2026 set, published 11 June 2026) in kilograms of CO2 equivalent per vehicle kilometre. They are
 * what a UK production's carbon report has to be built from, and they are quoted here rather than
 * averaged or adjusted, so that a figure this produces can be traced back to the row it came from.
 * {@code docs/carbon.md} lists every one with its source.
 *
 * <p>Two things this deliberately does not do. It does not model trucks: the published HGV factors
 * are per tonne-kilometre and depend on how laden the vehicle is — a rigid over 17 tonnes emits
 * about 18% more per kilometre fully laden than at half load — and CineScout knows neither the
 * weight nor the load, so a number here would be invention dressed as arithmetic. And it counts the
 * move itself, not the crew's journeys from home, which no part of the app can see.
 *
 * <p>Pure arithmetic, no Spring and no network, so the figures can be checked on their own.
 */
public final class CompanyMoveCarbon {

    /** A vehicle in the convoy, with its published factor in kg CO2e per vehicle kilometre. */
    public enum Vehicle {
        /** Fuel unknown, which is what a production hiring cars actually knows. */
        CAR("car", 0.16591),
        CAR_PETROL("petrol car", 0.16152),
        CAR_DIESEL("diesel car", 0.17265),
        CAR_HYBRID("hybrid car", 0.12961),
        /** Includes the power stations' emissions and the losses getting it down the wire. */
        CAR_ELECTRIC("electric car", 0.02951),
        /** Up to 3.5 tonnes: the camera, sparks and costume vans that make up most of a small unit. */
        VAN("van", 0.25612);

        private final String label;
        private final double kgPerKm;

        Vehicle(String label, double kgPerKm) {
            this.label = label;
            this.kgPerKm = kgPerKm;
        }

        public String label() {
            return label;
        }

        public double kgPerKm() {
            return kgPerKm;
        }

        /**
         * The same vehicle with a battery in it, where the published set has a figure for one. The
         * 2026 set has no electric-van row, so a van stays a van rather than being given a number
         * that nobody published.
         */
        public Vehicle electrified() {
            return this == VAN ? VAN : CAR_ELECTRIC;
        }
    }

    /**
     * What is moving. A production that has not said gets {@link #DEFAULT}, and the report says so
     * rather than pretending the number is about their unit in particular.
     */
    public record Convoy(Map<Vehicle, Integer> vehicles) {

        public Convoy {
            vehicles = new LinkedHashMap<>(vehicles);
            vehicles.values().removeIf(count -> count == null || count <= 0);
            if (vehicles.isEmpty()) {
                throw new IllegalArgumentException("a convoy has to have something in it");
            }
        }

        public static Convoy of(int cars, int vans) {
            Map<Vehicle, Integer> vehicles = new LinkedHashMap<>();
            vehicles.put(Vehicle.CAR, cars);
            vehicles.put(Vehicle.VAN, vans);
            return new Convoy(vehicles);
        }

        /** Every vehicle swapped for its electric equivalent, where the published set has one. */
        public Convoy electrified() {
            Map<Vehicle, Integer> swapped = new LinkedHashMap<>();
            vehicles.forEach((vehicle, count) ->
                    swapped.merge(vehicle.electrified(), count, Integer::sum));
            return new Convoy(swapped);
        }

        public int size() {
            return vehicles.values().stream().mapToInt(Integer::intValue).sum();
        }

        /** How it reads on the page: "3 cars and 2 vans". */
        public String describe() {
            List<String> parts = new ArrayList<>();
            vehicles.forEach((vehicle, count) ->
                    parts.add(count + " " + vehicle.label() + (count == 1 ? "" : "s")));
            return switch (parts.size()) {
                case 1 -> parts.get(0);
                case 2 -> parts.get(0) + " and " + parts.get(1);
                default -> String.join(", ", parts.subList(0, parts.size() - 1))
                        + " and " + parts.get(parts.size() - 1);
            };
        }
    }

    /**
     * Four cars and two vans: a small unit on a one-day shoot. A guess, stated as one, and the only
     * thing here that is not a published figure — which is why the report always says which convoy
     * it used.
     */
    public static final Convoy DEFAULT = Convoy.of(4, 2);

    /** The year of the factor set these numbers come from. */
    public static final int FACTOR_YEAR = 2026;

    /**
     * What one move costs.
     *
     * @param kilograms    kg CO2e for the whole convoy over this distance
     * @param ifElectric   the same move with every vehicle the published set electrifies, for comparison
     * @param kilometres   the distance it was worked out from
     * @param convoy       what was assumed to be moving
     * @param perVehicle   kg CO2e by kind of vehicle, so the biggest line is visible
     */
    public record Move(double kilograms, double ifElectric, double kilometres, Convoy convoy,
                       Map<String, Double> perVehicle) {

        /** What switching the cars would save, in kg CO2e. Never negative. */
        public double savingIfElectric() {
            return Math.max(0, round(kilograms - ifElectric));
        }

        /** One line for a call sheet or a report. */
        public String summary() {
            return String.format(Locale.ROOT, "%.1f km with %s: %s CO2e",
                    kilometres, convoy.describe(), weight(kilograms));
        }
    }

    private CompanyMoveCarbon() {
    }

    /** The carbon of moving {@code convoy} over {@code kilometres} of road. */
    public static Move move(double kilometres, Convoy convoy) {
        if (kilometres < 0 || Double.isNaN(kilometres) || Double.isInfinite(kilometres)) {
            throw new IllegalArgumentException("a distance cannot be " + kilometres);
        }
        Map<String, Double> perVehicle = new LinkedHashMap<>();
        double total = 0;
        for (Map.Entry<Vehicle, Integer> entry : convoy.vehicles().entrySet()) {
            double kilograms = entry.getKey().kgPerKm() * entry.getValue() * kilometres;
            perVehicle.merge(entry.getKey().label(), round(kilograms), Double::sum);
            total += kilograms;
        }
        double electric = 0;
        for (Map.Entry<Vehicle, Integer> entry : convoy.electrified().vehicles().entrySet()) {
            electric += entry.getKey().kgPerKm() * entry.getValue() * kilometres;
        }
        return new Move(round(total), round(electric), round(kilometres), convoy, perVehicle);
    }

    /** The same, for a whole day or a whole schedule. */
    public static Move total(List<Double> distances, Convoy convoy) {
        double kilometres = distances.stream().filter(d -> d != null && d > 0).mapToDouble(Double::doubleValue).sum();
        return move(kilometres, convoy);
    }

    /**
     * Kilograms, or tonnes once there are enough of them to be worth saying that way. Written for a
     * producer rather than an accountant: a figure under a kilogram is "under 1 kg", because a
     * company move measured to the gram is a false precision that nobody should act on.
     */
    public static String weight(double kilograms) {
        if (kilograms < 1) {
            return "under 1 kg";
        }
        if (kilograms < 1000) {
            return String.format(Locale.ROOT, "%.0f kg", kilograms);
        }
        return String.format(Locale.ROOT, "%.2f tonnes", kilograms / 1000);
    }

    private static double round(double value) {
        return Math.round(value * 100) / 100.0;
    }
}
