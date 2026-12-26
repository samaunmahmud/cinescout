package com.cinescout.web;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.reactive.server.WebTestClient.ResponseSpec;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The cheapest shooting order end to end: rates in, an order out, taking it, undoing it, and who may. */
class ShootOrderApiTest extends ApiTest {

    private static final String[] DATES = {"2027-03-01", "2027-03-02", "2027-03-03", "2027-03-04"};

    private JsonNode json(ResponseSpec response) {
        return response.expectBody(JsonNode.class).returnResult().getResponseBody();
    }

    /** Mara works the first and last of four days and Jones the two between, so as scheduled Mara waits twice. */
    private String shoot(Account owner, List<String> sceneIds) {
        String project = json(owner.client().post().uri("/api/projects").bodyValue(Map.of("title", "Night Shift")).exchange().expectStatus().isCreated())
                .path("id").asText();
        String[] who = {"MARA", "JONES", "JONES", "MARA"};
        for (int i = 0; i < DATES.length; i++) {
            String scene = json(owner.client().post().uri("/api/projects/" + project + "/scenes").bodyValue(Map.of("title", "Scene " + (i + 1),
                    "sceneNumber", i + 1, "sourceText", "INT. DINER - DAY\n\n" + who[i] + "\nStill here?")).exchange().expectStatus().isCreated())
                    .path("id").asText();
            owner.client().put().uri("/api/scenes/" + scene + "/shoot-dates").bodyValue(Map.of("shootDateStart", DATES[i])).exchange().expectStatus().isOk();
            sceneIds.add(scene);
        }
        return project;
    }

    private JsonNode order(Account who, String project, String query) {
        return json(who.client().get().uri("/api/projects/" + project + "/schedule/order" + query).exchange().expectStatus().isOk());
    }

    private static Map<String, Object> person(String name, Object rate, String from, String until) {
        Map<String, Object> person = new HashMap<>();
        person.put("name", name);
        person.put("dayRate", rate);
        person.put("availableFrom", from);
        person.put("availableUntil", until);
        return person;
    }

    private ResponseSpec setTerms(Account who, String project, Object... people) {
        return who.client().put().uri("/api/projects/" + project + "/cast-terms").bodyValue(Map.of("cast", List.of(people))).exchange();
    }

    @Test
    void findsTheOrderTakesItAndUndoesIt() {
        Account ada = register("Ada");
        List<String> scenes = new ArrayList<>();
        String project = shoot(ada, scenes);

        JsonNode days = order(ada, project, "");
        assertThat(days.path("measure").asText()).isEqualTo("DAYS");
        assertThat(days.path("costNow").asInt()).isEqualTo(2);
        assertThat(days.path("costThen").asInt()).isZero();

        setTerms(ada, project, person("MARA", "500.50", null, null), person("JONES", "200", null, null)).expectStatus().isNoContent();
        JsonNode plan = order(ada, project, "");
        assertThat(plan.path("status").asText()).isEqualTo("BEST");
        assertThat(plan.path("measure").asText()).isEqualTo("MONEY");
        assertThat(plan.path("currency").asText()).isEqualTo("GBP");
        assertThat(plan.path("costNow").decimalValue()).isEqualByComparingTo("1001.00");
        assertThat(plan.path("costThen").decimalValue()).isEqualByComparingTo("0");
        assertThat(plan.path("days").get(0).path("scenes").get(0).path("title").asText()).isEqualTo("Scene 1");
        assertThat(plan.path("moves")).isNotEmpty();

        Map<String, Object> take = Map.of("moves", plan.path("moves"));
        ada.client().post().uri("/api/projects/" + project + "/schedule/dates").bodyValue(take).exchange().expectStatus().isNoContent();
        JsonNode taken = order(ada, project, "");
        assertThat(taken.path("costNow").decimalValue()).isEqualByComparingTo("0");
        assertThat(taken.path("moves")).isEmpty();

        // The same plan again was worked out from a schedule that is gone.
        ada.client().post().uri("/api/projects/" + project + "/schedule/dates").bodyValue(take).exchange().expectStatus().isEqualTo(409);

        List<Map<String, Object>> back = new ArrayList<>();
        plan.path("moves").forEach(move -> back.add(Map.of("sceneId", move.path("sceneId"), "from", move.path("to"), "to", move.path("from"))));
        ada.client().post().uri("/api/projects/" + project + "/schedule/dates").bodyValue(Map.of("moves", back)).exchange().expectStatus().isNoContent();
        for (int i = 0; i < DATES.length; i++) {
            JsonNode scene = json(ada.client().get().uri("/api/scenes/" + scenes.get(i)).exchange().expectStatus().isOk());
            assertThat(scene.path("shootDateStart").asText()).isEqualTo(DATES[i]);
            assertThat(scene.path("shootDateEnd").isNull()).as("a scene with no last day is not given one").isTrue();
        }
        JsonNode log = json(ada.client().get().uri("/api/projects/" + project + "/activity?kind=SCHEDULE").exchange().expectStatus().isOk());
        assertThat(log.path("items").size() + log.path("content").size()).isGreaterThan(DATES.length);
    }

    @Test
    void oneStaleDateStopsEveryMove() {
        Account ada = register("Ada");
        List<String> scenes = new ArrayList<>();
        String project = shoot(ada, scenes);
        Map<String, Object> good = Map.of("sceneId", scenes.get(0), "from", Map.of("start", DATES[0]), "to", Map.of("start", DATES[1]));
        Map<String, Object> stale = Map.of("sceneId", scenes.get(1), "from", Map.of("start", DATES[3]), "to", Map.of("start", DATES[0]));

        ada.client().post().uri("/api/projects/" + project + "/schedule/dates").bodyValue(Map.of("moves", List.of(good, stale)))
                .exchange().expectStatus().isEqualTo(409);

        JsonNode first = json(ada.client().get().uri("/api/scenes/" + scenes.get(0)).exchange().expectStatus().isOk());
        assertThat(first.path("shootDateStart").asText()).isEqualTo(DATES[0]);
    }

    @Test
    void keepsToAvailabilityBookingsAndTheDaysTheUserKeeps() {
        Account ada = register("Ada");
        List<String> scenes = new ArrayList<>();
        String project = shoot(ada, scenes);

        assertThat(order(ada, project, "?keep=" + DATES[0] + "&keep=" + DATES[3]).path("costThen").asInt()).isEqualTo(2);

        String venue = json(ada.client().post().uri("/api/scenes/" + scenes.get(3) + "/locations").bodyValue(Map.of("name", "Starlite Diner"))
                .exchange().expectStatus().isCreated()).path("id").asText();
        ada.client().put().uri("/api/locations/" + venue).bodyValue(Map.of("status", "CONFIRMED")).exchange().expectStatus().isOk();
        ada.client().put().uri("/api/locations/" + venue + "/availability").bodyValue(Map.of("from", DATES[3], "to", DATES[3], "state", "HELD"))
                .exchange().expectStatus().is2xxSuccessful();
        assertThat(order(ada, project, "").path("days").get(3).path("fixed").asText()).isEqualTo("VENUE_BOOKED");

        setTerms(ada, project, person("MARA", null, null, DATES[2])).expectStatus().isNoContent();
        JsonNode stuck = order(ada, project, "");
        assertThat(stuck.path("status").asText()).isEqualTo("NO_ORDER");
        assertThat(stuck.path("costThen").isNull()).isTrue();
        assertThat(stuck.path("brokenNow").get(0).asText()).contains("MARA").contains("Thu 4 Mar");

        // Nothing said about a person is the same as never having said it.
        setTerms(ada, project, person("MARA", null, null, null)).expectStatus().isNoContent();
        assertThat(order(ada, project, "").path("status").asText()).isEqualTo("BEST");
    }

    @Test
    void viewersMayAskButNotChangeAndOutsidersSeeNothing() {
        Account ada = register("Ada");
        Account vic = register("Vic");
        Account mal = register("Mal");
        List<String> scenes = new ArrayList<>();
        String project = shoot(ada, scenes);
        ada.client().post().uri("/api/projects/" + project + "/members").bodyValue(Map.of("email", vic.email(), "role", "VIEWER"))
                .exchange().expectStatus().is2xxSuccessful();
        Map<String, Object> move = Map.of("moves", List.of(Map.of("sceneId", scenes.get(0), "from", Map.of("start", DATES[0]),
                "to", Map.of("start", DATES[1]))));

        order(vic, project, "");
        setTerms(vic, project, person("MARA", 1, null, null)).expectStatus().isForbidden();
        vic.client().post().uri("/api/projects/" + project + "/schedule/dates").bodyValue(move).exchange().expectStatus().isForbidden();
        mal.client().get().uri("/api/projects/" + project + "/schedule/order").exchange().expectStatus().isNotFound();
        mal.client().post().uri("/api/projects/" + project + "/schedule/dates").bodyValue(move).exchange().expectStatus().isNotFound();

        // A scene of another production is not found through this one.
        List<String> others = new ArrayList<>();
        shoot(mal, others);
        ada.client().post().uri("/api/projects/" + project + "/schedule/dates").bodyValue(Map.of("moves", List.of(Map.of("sceneId", others.get(0),
                "from", Map.of("start", DATES[0]), "to", Map.of("start", DATES[1]))))).exchange().expectStatus().isNotFound();

        setTerms(ada, project, person("MARA", -1, null, null)).expectStatus().isBadRequest();
        setTerms(ada, project, person("MARA", 1, DATES[1], DATES[0])).expectStatus().isBadRequest();
    }
}
