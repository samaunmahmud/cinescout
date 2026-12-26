package com.cinescout.logistics.clearance;

import com.cinescout.logistics.clearance.ClearanceCheck.Clearance;
import com.cinescout.logistics.clearance.ClearanceCheck.Restriction;
import com.cinescout.logistics.clearance.ClearanceCheck.Sort;
import com.cinescout.logistics.clearance.ClearanceCheck.Verdict;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Whether the unit's vehicles fit the route the app planned for them. */
class ClearanceCheckTest {

    private static Restriction height(String value, String road) {
        return new Restriction(1, road, Sort.HEIGHT, RoadLimit.length(value), true, 51.5, -0.1);
    }

    private static Restriction weight(String value) {
        return new Restriction(2, "Mill Lane", Sort.WEIGHT, RoadLimit.weight(value), false, 51.5, -0.1);
    }

    @Test
    void aBridgeLowerThanTheTruckBlocksTheRouteAndSaysWhichVehicleAndByHowMuch() {
        // The grip truck stands 4.00 m; the bridge is 3.80 m.
        Clearance clearance = ClearanceCheck.check(List.of(height("3.8", "Bridge Road")), List.of(Convoy.TRUCK));

        assertThat(clearance.verdict()).isEqualTo(Verdict.BLOCKED);
        assertThat(clearance.findings()).singleElement().satisfies(finding -> {
            assertThat(finding.summary()).contains("7.5t truck", "4.00 m", "3.80 m", "Bridge Road", "does not fit");
            assertThat(finding.spareMetresOrTonnes()).isLessThan(0);
        });
        assertThat(clearance.summary()).contains("stops the 7.5t truck", "another way round");
    }

    @Test
    void theVanGetsThroughABridgeThatStopsTheTruckAndTheRouteStillCountsAsBlocked() {
        // Checking the convoy as a whole: one vehicle not fitting is enough to stop the move.
        Clearance clearance = ClearanceCheck.check(List.of(height("3.0", "Bridge Road")), Convoy.standard());

        assertThat(clearance.verdict()).isEqualTo(Verdict.BLOCKED);
        assertThat(clearance.findings().getFirst().convoy()).isEqualTo(Convoy.TRUCK);
    }

    @Test
    void aClearanceWithinTheMarginACabNoticeIsAllowedIsACloseCallRatherThanAPass() {
        // 4.10 m over a truck declared at 4.00 m. The Construction and Use Regulations let that
        // notice read up to 150 mm high, so the truck may really be 4.15 m and not fit at all.
        Clearance clearance = ClearanceCheck.check(List.of(height("4.1", "Station Road")), List.of(Convoy.TRUCK));

        assertThat(clearance.verdict()).isEqualTo(Verdict.TIGHT);
        assertThat(clearance.findings().getFirst().summary()).contains("10 cm in it", "measure before the day");
    }

    @Test
    void aComfortableClearancePassesWithTheRoomToSpareSpeltOut() {
        Clearance clearance = ClearanceCheck.check(List.of(height("4.8", "Station Road")), List.of(Convoy.TRUCK));

        assertThat(clearance.verdict()).isEqualTo(Verdict.CLEAR);
        assertThat(clearance.findings().getFirst().summary()).contains("clears the 4.80 m limit", "80 cm");
    }

    @Test
    void nothingIsTakenOffASignedHeightBecauseTheSignAlreadyAllowsForSuspensionBounce() {
        // Network Rail's protocol says the signed figure already carries that margin. Shaving it
        // again here would block routes that are fine and teach people to ignore the warning.
        assertThat(ClearanceCheck.check(List.of(height("4.0", "Bridge Road")), List.of(Convoy.TRUCK)).verdict())
                .isEqualTo(Verdict.TIGHT);
        assertThat(ClearanceCheck.check(List.of(height("3.99", "Bridge Road")), List.of(Convoy.TRUCK)).verdict())
                .isEqualTo(Verdict.BLOCKED);
    }

    @Test
    void aTagThisCannotReadComesBackAsUnknownRatherThanDisappearing() {
        Clearance clearance = ClearanceCheck.check(List.of(height("low bridge", "Mill Lane")), List.of(Convoy.TRUCK));

        assertThat(clearance.verdict()).isEqualTo(Verdict.UNKNOWN);
        assertThat(clearance.toCheck()).isEqualTo(1);
        assertThat(clearance.findings().getFirst().summary()).contains("\"low bridge\"", "Go and look");
    }

    @Test
    void belowDefaultIsAWarningWithNoFigureSoItHasToBeMeasured() {
        Clearance clearance = ClearanceCheck.check(List.of(height("below_default", "Mill Lane")), List.of(Convoy.TRUCK));

        assertThat(clearance.verdict()).isEqualTo(Verdict.UNKNOWN);
        assertThat(clearance.findings().getFirst().summary()).contains("no figure given", "Measure it");
    }

    @Test
    void anUnsignedBridgePassesTheVanButNotTheArticBecauseUnsignedOnlyPromisesFourNinetyFive() {
        // A UK bridge under 16'3" is signed, so "no sign" means at least 4.95 m and no more. An
        // articulated lorry at 4.95 m is exactly at that figure, which is not a promise.
        assertThat(ClearanceCheck.check(List.of(height("default", "Mill Lane")), List.of(Convoy.VAN)).verdict())
                .isEqualTo(Verdict.CLEAR);

        Clearance artic = ClearanceCheck.check(List.of(height("default", "Mill Lane")), List.of(Convoy.ARTIC));
        assertThat(artic.verdict()).isEqualTo(Verdict.UNKNOWN);
        assertThat(artic.findings().getFirst().summary()).contains("only promises 4.95 m");
    }

    @Test
    void aWeightLimitIsJudgedWithoutTheHeightMarginBecauseABridgeDoesNotBounce() {
        assertThat(ClearanceCheck.check(List.of(weight("7.5")), List.of(Convoy.TRUCK)).verdict())
                .isEqualTo(Verdict.CLEAR);
        assertThat(ClearanceCheck.check(List.of(weight("7.5")), List.of(Convoy.DOUBLE_DECKER)).verdict())
                .isEqualTo(Verdict.BLOCKED);
    }

    @Test
    void theWorstFindingComesFirstSoTheOneThatStopsTheDayIsAtTheTop() {
        Clearance clearance = ClearanceCheck.check(List.of(
                height("4.8", "Fine Street"),
                height("mystery", "Odd Street"),
                height("3.2", "Low Street"),
                height("4.05", "Tight Street")), List.of(Convoy.TRUCK));

        assertThat(clearance.findings()).extracting(f -> f.restriction().road())
                .containsExactly("Low Street", "Tight Street", "Odd Street", "Fine Street");
        assertThat(clearance.verdict()).isEqualTo(Verdict.BLOCKED);
        assertThat(clearance.restrictionsFound()).isEqualTo(4);
    }

    @Test
    void findingNothingIsNotAPassAndTheWordingSaysSo() {
        // An empty result means nobody has surveyed the road, not that the road is clear. Calling
        // that CLEAR would be the most dangerous thing this class could do.
        Clearance clearance = ClearanceCheck.check(List.of(), Convoy.standard());

        assertThat(clearance.verdict()).isEqualTo(Verdict.UNKNOWN);
        assertThat(clearance.summary())
                .contains("not the same as none being there", "read the signs")
                .doesNotContain("clear");
    }

    @Test
    void withNoConvoyGivenItChecksTheVanAndTheTruckARealUnitWouldBring() {
        Clearance clearance = ClearanceCheck.check(List.of(height("3.0", "Low Street")), List.of());

        assertThat(clearance.verdict()).isEqualTo(Verdict.BLOCKED);
        assertThat(clearance.findings().getFirst().convoy()).isEqualTo(Convoy.TRUCK);
    }
}
