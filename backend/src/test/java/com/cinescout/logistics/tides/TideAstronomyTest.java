package com.cinescout.logistics.tides;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The astronomy, held to figures that did not come from this code.
 *
 * <p>The speeds below were taken from the constituent table shipped with UTide (Codiga's UTide,
 * ported to Python), read in {@code tools/tide_reference.py}. They are quoted here in cycles per
 * hour exactly as that table gives them, so this test fails if the Doodson numbers or the rates of
 * the astronomical longitudes are ever changed.
 */
class TideAstronomyTest {

    /** Cycles per hour, from UTide's own table. */
    private static final Map<Constituent, Double> UTIDE_FREQUENCIES = Map.of(
            Constituent.M2, 0.0805114007,
            Constituent.S2, 0.0833333333,
            Constituent.N2, 0.0789992488,
            Constituent.K2, 0.0835614924,
            Constituent.K1, 0.0417807462,
            Constituent.O1, 0.0387306544,
            Constituent.P1, 0.0415525871,
            Constituent.Q1, 0.0372185026,
            Constituent.M4, 0.1610228013,
            Constituent.MS4, 0.1638447340);

    @Test
    void everyConstituentSpeedMatchesUtidesTable() {
        for (Map.Entry<Constituent, Double> e : UTIDE_FREQUENCIES.entrySet()) {
            double cyclesPerHour = TideAstronomy.speedDegreesPerHour(e.getKey()) / 360.0;
            assertThat(cyclesPerHour).as("%s", e.getKey())
                    .isCloseTo(e.getValue(), org.assertj.core.data.Offset.offset(2e-10));
        }
    }

    @Test
    void theTableCoversEveryConstituentTheEngineOffers() {
        assertThat(UTIDE_FREQUENCIES.keySet()).containsExactlyInAnyOrder(Constituent.values());
    }

    @Test
    void everyConstituentHasANodalCorrection() {
        // The switch in TideAstronomy is exhaustive over the enum, so this would not compile if one
        // were missing; the test guards the values rather than their presence.
        for (Constituent c : Constituent.values()) {
            for (double node : new double[]{0, 90, 180, 270, 359}) {
                TideAstronomy.Nodal nodal = TideAstronomy.nodal(c, node);
                assertThat(nodal.f()).as("%s at node %s", c, node).isBetween(0.5, 2.0);
                assertThat(nodal.u()).as("%s at node %s", c, node).isBetween(-45.0, 45.0);
            }
        }
    }

    /**
     * The node goes round in 18.61 years, so f must come back to where it started. M2 swings by
     * about 4% over the cycle and K2 by nearly 30%, which is why leaving the correction out is not
     * an option.
     */
    @Test
    void nodalFactorsRepeatOverTheNodeCycleAndSwingByTheKnownAmount() {
        for (Constituent c : Constituent.values()) {
            assertThat(TideAstronomy.nodal(c, 0).f())
                    .isCloseTo(TideAstronomy.nodal(c, 360).f(), org.assertj.core.data.Offset.offset(1e-12));
        }

        double m2Low = TideAstronomy.nodal(Constituent.M2, 0).f();
        double m2High = TideAstronomy.nodal(Constituent.M2, 180).f();
        assertThat((m2High - m2Low) / m2Low).isBetween(0.03, 0.09);

        double k2Low = TideAstronomy.nodal(Constituent.K2, 180).f();
        double k2High = TideAstronomy.nodal(Constituent.K2, 0).f();
        assertThat((k2High - k2Low) / k2Low).isBetween(0.5, 1.0);

        assertThat(TideAstronomy.nodal(Constituent.S2, 123).f()).isEqualTo(1.0);
        assertThat(TideAstronomy.nodal(Constituent.S2, 123).u()).isEqualTo(0.0);
    }

    /** M4 is M2 twice over, so its correction must be M2's squared and doubled. */
    @Test
    void shallowWaterConstituentsFollowTheTideThatDrivesThem() {
        for (double node : new double[]{0, 47, 123, 300}) {
            TideAstronomy.Nodal m2 = TideAstronomy.nodal(Constituent.M2, node);
            TideAstronomy.Nodal m4 = TideAstronomy.nodal(Constituent.M4, node);
            assertThat(m4.f()).isCloseTo(m2.f() * m2.f(), org.assertj.core.data.Offset.offset(1e-12));
            assertThat(m4.u()).isCloseTo(2 * m2.u(), org.assertj.core.data.Offset.offset(1e-12));
        }
        assertThat(TideAstronomy.speedDegreesPerHour(Constituent.M4))
                .isCloseTo(2 * TideAstronomy.speedDegreesPerHour(Constituent.M2),
                        org.assertj.core.data.Offset.offset(1e-9));
        assertThat(TideAstronomy.speedDegreesPerHour(Constituent.MS4))
                .isCloseTo(TideAstronomy.speedDegreesPerHour(Constituent.M2)
                        + TideAstronomy.speedDegreesPerHour(Constituent.S2),
                        org.assertj.core.data.Offset.offset(1e-9));
    }

    /**
     * S2 is the solar semidiurnal tide, so its argument must advance by exactly 30 degrees an hour:
     * two turns a day against the mean sun. This is the one speed that can be checked by hand.
     */
    @Test
    void theSolarSemidiurnalSpeedIsExactlyThirtyDegreesAnHour() {
        assertThat(TideAstronomy.speedDegreesPerHour(Constituent.S2))
                .isCloseTo(30.0, org.assertj.core.data.Offset.offset(1e-6));
    }

    @Test
    void theAnglesAdvanceAtTheRatesTheSpeedsAreBuiltFrom() {
        Instant start = Instant.parse("2026-06-18T00:00:00Z");
        TideAstronomy.Angles a = TideAstronomy.angles(start);
        TideAstronomy.Angles b = TideAstronomy.angles(start.plusSeconds(3600));

        assertThat(wrapped(b.s() - a.s())).isCloseTo(0.54901650, org.assertj.core.data.Offset.offset(1e-6));
        assertThat(wrapped(b.h() - a.h())).isCloseTo(0.04106864, org.assertj.core.data.Offset.offset(1e-6));
        assertThat(wrapped(b.tau() - a.tau())).isCloseTo(14.49205212, org.assertj.core.data.Offset.offset(1e-5));
    }

    private static double wrapped(double degrees) {
        return (degrees % 360 + 540) % 360 - 180;
    }
}
