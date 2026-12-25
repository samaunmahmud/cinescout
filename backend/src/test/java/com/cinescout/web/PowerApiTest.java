package com.cinescout.web;

import org.junit.jupiter.api.Test;

import java.util.Map;

/** The power endpoint: arithmetic behind the session cookie, with the ranges the fields allow enforced. */
class PowerApiTest extends ApiTest {

    private static Map<String, Object> body(Object volts, Object circuitAmps, Object circuitCount, Object loads) {
        return Map.of("volts", volts, "circuitAmps", circuitAmps, "circuitCount", circuitCount, "loads", loads);
    }

    private static Map<String, Object> lamp(String name, int watts, int quantity, boolean continuous) {
        return Map.of("name", name, "watts", watts, "quantity", quantity, "continuous", continuous);
    }

    @Test
    void worksOutWhetherTheSupplyCarriesTheLoad() {
        register("Ada").client().post().uri("/api/power/plan")
                .bodyValue(body(230, 32, 4, new Object[] {lamp("2k fresnel", 2000, 3, true)}))
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.verdict").isEqualTo("FITS")
                .jsonPath("$.connectedWatts").isEqualTo(6000)
                .jsonPath("$.continuousWatts").isEqualTo(6000)
                .jsonPath("$.requiredAmps").isEqualTo(33)
                .jsonPath("$.availableAmps").isEqualTo(128)
                .jsonPath("$.circuitsNeeded").isEqualTo(2)
                .jsonPath("$.shortfallWatts").isEqualTo(0)
                .jsonPath("$.unplaceable").isEmpty();
    }

    @Test
    void saysTheLoadIsTooBigForTheBoard() {
        register("Bea").client().post().uri("/api/power/plan")
                .bodyValue(body(230, 32, 4, new Object[] {lamp("5k fresnel", 5000, 10, true)}))
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.verdict").isEqualTo("NEEDS_MORE_POWER")
                .jsonPath("$.shortfallWatts").isEqualTo(26448);
    }

    /** Only the NEC's own territories get the NEC cited at them. */
    @Test
    void citesTheRuleOnlyWhereItApplies() {
        Account cal = register("Cal");
        cal.client().post().uri("/api/power/plan")
                .bodyValue(body(120, 20, 4, new Object[] {lamp("1k", 1000, 1, true)}))
                .exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.explanation[1]").value(line -> {
                    if (!line.toString().contains("NEC 210.20(A)")) {
                        throw new AssertionError("expected the NEC to be cited at 120 V, got: " + line);
                    }
                });
        cal.client().post().uri("/api/power/plan")
                .bodyValue(body(230, 32, 4, new Object[] {lamp("1k", 1000, 1, true)}))
                .exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.explanation[1]").value(line -> {
                    if (line.toString().contains("NEC 210.20(A)")) {
                        throw new AssertionError("the NEC must not be cited at 230 V, got: " + line);
                    }
                });
    }

    @Test
    void refusesASupplyOrLoadOutsideTheRanges() {
        Account dee = register("Dee");
        dee.client().post().uri("/api/power/plan")
                .bodyValue(body(0, 32, 4, new Object[] {lamp("1k", 1000, 1, true)}))
                .exchange().expectStatus().isBadRequest();
        dee.client().post().uri("/api/power/plan")
                .bodyValue(body(230, 32, -1, new Object[] {lamp("1k", 1000, 1, true)}))
                .exchange().expectStatus().isBadRequest();
        dee.client().post().uri("/api/power/plan")
                .bodyValue(body(230, 32, 4, new Object[] {lamp("  ", 1000, 1, true)}))
                .exchange().expectStatus().isBadRequest();
        dee.client().post().uri("/api/power/plan")
                .bodyValue(body(230, 32, 4, new Object[] {lamp("too big", 100_001, 1, true)}))
                .exchange().expectStatus().isBadRequest();
    }

    @Test
    void needsCredentials() {
        web.post().uri("/api/power/plan")
                .bodyValue(body(230, 32, 4, new Object[] {lamp("1k", 1000, 1, true)}))
                .exchange()
                .expectStatus().isUnauthorized();
    }
}
