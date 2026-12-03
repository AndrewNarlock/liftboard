package com.liftboard.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.domain.VerificationStatus;
import com.liftboard.users.domain.Division;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;

/**
 * Logging, deleting and listing lifts end to end (docs/PLAN.md section 5.4), including the
 * authorization cases: user B can never delete or (when private) read user A's lifts.
 */
class LiftIT extends IntegrationTest {

    private static final double GYM_LAT = 12.5;
    private static final double GYM_LON = 45.5;

    @Autowired
    private JdbcClient jdbc;

    private TestAccount alice;
    private UUID gym;

    @BeforeEach
    void setUp() throws Exception {
        alice = signUp();
        gym = Fixtures.gymAt(jdbc, "Lift IT " + UUID.randomUUID(), GYM_LAT + Math.random() * 0.01, GYM_LON);
    }

    @Test
    void aLoggedLiftGoesOnTheUnverifiedBoardWithASnapshot() throws Exception {
        recordBodyWeight(alice, "82.5");

        HttpResponse<String> response = log(alice, lift(gym, "SQUAT", "140", 5));

        assertThat(response.statusCode()).isEqualTo(201);
        JsonNode body = body(response);
        assertThat(body.get("verificationStatus").asString()).isEqualTo("UNVERIFIED");
        assertThat(body.get("e1rmKg").decimalValue()).isEqualByComparingTo("163.34");
        assertThat(body.get("weightKg").decimalValue()).isEqualByComparingTo("140");
        assertThat(body.get("reps").asInt()).isEqualTo(5);
        assertThat(body.get("gymId").asString()).isEqualTo(gym.toString());
        assertThat(body.get("gymName").asString()).startsWith("Lift IT ");
        assertThat(body.has("bodyweightKgAtLift")).as("the snapshot is private").isFalse();
        assertThat(body.has("ageAtLift")).isFalse();

        UUID id = UUID.fromString(body.get("id").asString());
        Map<String, Object> row = jdbc.sql("SELECT age_at_lift, bodyweight_kg_at_lift, division_at_lift, far_from_gym"
                + " FROM lifts WHERE id = :id").param("id", id).query().singleRow();
        assertThat(((Number) row.get("age_at_lift")).intValue()).isEqualTo(30);
        assertThat(row.get("bodyweight_kg_at_lift").toString()).isEqualTo("82.50");
        assertThat(row.get("division_at_lift")).isEqualTo("OPEN");
        assertThat(row.get("far_from_gym")).as("no location sent").isNull();
        // The record table is updated by the outbox right after the request's transaction commits.
        assertThat(bestLiftAt(gym, alice.id(), LiftType.SQUAT)).isEqualTo(id);
    }

    @Test
    void aLiftNeedsABodyWeightLessThan30DaysOld() throws Exception {
        HttpResponse<String> none = log(alice, lift(gym, "BENCH", "100", 1));
        assertThat(none.statusCode()).isEqualTo(400);
        assertThat(body(none).get("errors").get(0).get("field").asString()).isEqualTo("bodyWeightKg");

        jdbc.sql("INSERT INTO body_weight_log (id, user_id, weight_kg, recorded_at, created_at)"
                + " VALUES (:id, :user, 80, now() - interval '31 days', now())")
                .param("id", UUID.randomUUID()).param("user", alice.id()).update();
        HttpResponse<String> stale = log(alice, lift(gym, "BENCH", "100", 1));
        assertThat(stale.statusCode()).isEqualTo(400);
        assertThat(body(stale).get("errors").get(0).get("field").asString()).isEqualTo("bodyWeightKg");

        Map<String, Object> withWeight = lift(gym, "BENCH", "100", 1);
        withWeight.put("bodyWeightKg", 79.4);
        assertThat(log(alice, withWeight).statusCode()).isEqualTo(201);
        JsonNode me = body(call("GET", "/api/v1/users/me", null, alice.accessToken()));
        assertThat(me.get("bodyWeightKg").decimalValue()).as("recorded first").isEqualByComparingTo("79.4");
    }

    @Test
    void valuesAreChecked() throws Exception {
        recordBodyWeight(alice, "70");

        assertField(log(alice, lift(gym, "BENCH", "450.5", 1)), "weightKg");
        assertThat(log(alice, lift(gym, "OHP", "60", 1)).statusCode()).as("overhead press is no longer a lift")
                .isEqualTo(400);
        assertField(log(alice, lift(gym, "SQUAT", "0.5", 1)), "weightKg");
        assertField(log(alice, lift(gym, "SQUAT", "100.123", 1)), "weightKg");
        assertField(log(alice, lift(gym, "SQUAT", "100", 0)), "reps");
        assertField(log(alice, lift(gym, "SQUAT", "100", 11)), "reps");
        Map<String, Object> longNote = lift(gym, "SQUAT", "100", 1);
        longNote.put("note", "x".repeat(281));
        assertField(log(alice, longNote), "note");
        Map<String, Object> halfLocation = lift(gym, "SQUAT", "100", 1);
        halfLocation.put("latitude", 10.0);
        assertField(log(alice, halfLocation), "latitude");
        Map<String, Object> badBodyWeight = lift(gym, "SQUAT", "100", 1);
        badBodyWeight.put("bodyWeightKg", 20);
        assertField(log(alice, badBodyWeight), "bodyWeightKg");

        HttpResponse<String> badType = log(alice, lift(gym, "CURL", "30", 5));
        assertThat(badType.statusCode()).isEqualTo(400);
        assertThat(count(alice.id())).isZero();
    }

    @Test
    void aClientCannotSetTheVerificationStatus() throws Exception {
        recordBodyWeight(alice, "90");
        Map<String, Object> sneaky = lift(gym, "DEADLIFT", "200", 1);
        sneaky.put("verificationStatus", "VERIFIED");

        HttpResponse<String> response = log(alice, sneaky);

        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(body(response).get("code").asString()).isEqualTo("MALFORMED_REQUEST");
        assertThat(count(alice.id())).isZero();
    }

    @Test
    void theGymMustExistAndBeOpen() throws Exception {
        recordBodyWeight(alice, "90");
        assertThat(log(alice, lift(UUID.randomUUID(), "SQUAT", "100", 1)).statusCode()).isEqualTo(404);

        Fixtures.closeGym(jdbc, gym);
        assertField(log(alice, lift(gym, "SQUAT", "100", 1)), "gymId");
    }

    @Test
    void atMost20LiftsIn24Hours() throws Exception {
        recordBodyWeight(alice, "75");
        for (int i = 0; i < 20; i++) {
            assertThat(log(alice, lift(gym, "BENCH", Integer.toString(60 + i), 1)).statusCode()).isEqualTo(201);
        }

        HttpResponse<String> blocked = log(alice, lift(gym, "BENCH", "100", 1));

        assertThat(blocked.statusCode()).isEqualTo(429);
        assertThat(body(blocked).get("code").asString()).isEqualTo("RATE_LIMITED");
        long retryAfter = Long.parseLong(blocked.headers().firstValue("Retry-After").orElseThrow());
        assertThat(retryAfter).isBetween(86_000L, 86_400L);
        assertThat(count(alice.id())).isEqualTo(20);
    }

    @Test
    void theLocationOnlyFlagsLiftsFarFromTheGymAndIsNeverStored() throws Exception {
        recordBodyWeight(alice, "75");
        double gymLat = jdbc.sql("SELECT latitude FROM gyms WHERE id = :id").param("id", gym).query(Double.class).single();

        Map<String, Object> near = lift(gym, "SQUAT", "100", 1);
        near.put("latitude", gymLat + 0.001);
        near.put("longitude", GYM_LON);
        Map<String, Object> far = lift(gym, "SQUAT", "110", 1);
        far.put("latitude", gymLat + 0.01);
        far.put("longitude", GYM_LON);

        UUID nearId = UUID.fromString(body(log(alice, near)).get("id").asString());
        UUID farId = UUID.fromString(body(log(alice, far)).get("id").asString());

        assertThat(farFromGym(nearId)).isFalse();
        assertThat(farFromGym(farId)).isTrue();
        List<String> columns = jdbc.sql("SELECT column_name FROM information_schema.columns WHERE table_name = 'lifts'")
                .query(String.class).list();
        assertThat(columns).noneMatch(c -> c.contains("lat") || c.contains("lon") || c.contains("location"));
    }

    @Test
    void anOwnerDeletesALiftAndTheRecordFallsBackToTheNextBest() throws Exception {
        recordBodyWeight(alice, "75");
        UUID small = UUID.fromString(body(log(alice, lift(gym, "DEADLIFT", "150", 1))).get("id").asString());
        UUID big = UUID.fromString(body(log(alice, lift(gym, "DEADLIFT", "180", 1))).get("id").asString());
        assertThat(bestLiftAt(gym, alice.id(), LiftType.DEADLIFT)).isEqualTo(big);

        assertThat(call("DELETE", "/api/v1/lifts/" + big, null, alice.accessToken()).statusCode()).isEqualTo(204);

        assertThat(bestLiftAt(gym, alice.id(), LiftType.DEADLIFT)).isEqualTo(small);
        assertThat(call("DELETE", "/api/v1/lifts/" + big, null, alice.accessToken()).statusCode()).isEqualTo(404);
        assertThat(call("DELETE", "/api/v1/lifts/" + small, null, alice.accessToken()).statusCode()).isEqualTo(204);
        assertThat(bestLiftAt(gym, alice.id(), LiftType.DEADLIFT)).as("no lifts, no record").isNull();
    }

    @Test
    void userCannotDeleteAnotherUsersLift() throws Exception {
        TestAccount bob = signUp();
        recordBodyWeight(alice, "75");
        UUID aliceLift = UUID.fromString(body(log(alice, lift(gym, "SQUAT", "120", 3))).get("id").asString());

        HttpResponse<String> attempt = call("DELETE", "/api/v1/lifts/" + aliceLift, null, bob.accessToken());

        assertThat(attempt.statusCode()).as("404, so existence is not revealed").isEqualTo(404);
        assertThat(jdbc.sql("SELECT count(*) FROM lifts WHERE id = :id").param("id", aliceLift).query(Long.class).single())
                .isEqualTo(1);
        assertThat(call("DELETE", "/api/v1/lifts/" + aliceLift, null, null).statusCode()).isEqualTo(401);
    }

    @Test
    void historyIsPagedNewestFirstAndRespectsPrivateProfiles() throws Exception {
        TestAccount bob = signUp();
        recordBodyWeight(alice, "75");
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            ids.add(body(log(alice, lift(gym, "BENCH", Integer.toString(40 + i), 1))).get("id").asString());
        }

        List<String> seen = new ArrayList<>();
        String cursor = null;
        do {
            String path = "/api/v1/users/" + alice.username() + "/lifts?limit=2" + (cursor == null ? "" : "&cursor=" + cursor);
            JsonNode page = body(call("GET", path, null, bob.accessToken()));
            page.get("lifts").forEach(l -> seen.add(l.get("id").asString()));
            cursor = page.hasNonNull("nextCursor") ? page.get("nextCursor").asString() : null;
        } while (cursor != null);
        assertThat(seen).containsExactlyElementsOf(ids.reversed());

        call("PATCH", "/api/v1/users/me", Map.of("profileVisibility", "FOLLOWERS"), alice.accessToken());
        String path = "/api/v1/users/" + alice.username() + "/lifts";
        assertThat(call("GET", path, null, bob.accessToken()).statusCode()).isEqualTo(403);
        assertThat(call("GET", path, null, alice.accessToken()).statusCode()).isEqualTo(200);
        assertThat(call("GET", "/api/v1/users/nobody_" + UUID.randomUUID().toString().substring(0, 8) + "/lifts", null,
                bob.accessToken()).statusCode()).isEqualTo(404);
        assertThat(call("GET", path + "?cursor=garbage", null, alice.accessToken()).statusCode()).isEqualTo(400);
        assertThat(call("GET", path + "?limit=51", null, alice.accessToken()).statusCode()).isEqualTo(400);
    }

    @Test
    void aLiftKeepsItsSnapshotWhenTheProfileChanges() throws Exception {
        recordBodyWeight(alice, "75");
        UUID id = UUID.fromString(body(log(alice, lift(gym, "SQUAT", "100", 1))).get("id").asString());

        call("PATCH", "/api/v1/users/me", Map.of("division", "WOMEN"), alice.accessToken());
        recordBodyWeight(alice, "90");

        Map<String, Object> row = jdbc.sql("SELECT division_at_lift, bodyweight_kg_at_lift FROM lifts WHERE id = :id")
                .param("id", id).query().singleRow();
        assertThat(row.get("division_at_lift")).isEqualTo("OPEN");
        assertThat(row.get("bodyweight_kg_at_lift").toString()).isEqualTo("75.00");
    }

    @Test
    void deletingTheAccountRemovesLiftsAndRecordsAndTheExportHasThem() throws Exception {
        recordBodyWeight(alice, "75");
        log(alice, lift(gym, "SQUAT", "100", 2));

        JsonNode export = body(call("GET", "/api/v1/users/me/export", null, alice.accessToken()));
        JsonNode lifts = export.get("other").get("lifts");
        assertThat(lifts.size()).isEqualTo(1);
        assertThat(lifts.get(0).get("bodyWeightKgAtLift").decimalValue()).as("the owner gets everything")
                .isEqualByComparingTo("75");

        assertThat(call("DELETE", "/api/v1/users/me", null, alice.accessToken()).statusCode()).isEqualTo(204);

        assertThat(count(alice.id())).isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM gym_records WHERE user_id = :u").param("u", alice.id())
                .query(Long.class).single()).isZero();
    }

    @Test
    void liftsInsertedForOtherUsersAreNotListedAsMine() throws Exception {
        UUID other = Fixtures.user(jdbc, Division.MEN, true, false);
        Fixtures.lift(jdbc, other, gym, LiftType.BENCH, "100", 1, "80", 30, Division.MEN, VerificationStatus.UNVERIFIED,
                Instant.now().truncatedTo(ChronoUnit.MILLIS));

        JsonNode page = body(call("GET", "/api/v1/users/" + alice.username() + "/lifts", null, alice.accessToken()));

        assertThat(page.get("lifts").size()).isZero();
    }

    // --- helpers ---

    private void recordBodyWeight(TestAccount account, String kg) throws Exception {
        HttpResponse<String> response = call("POST", "/api/v1/users/me/body-weight",
                Map.of("weightKg", new java.math.BigDecimal(kg)), account.accessToken());
        assertThat(response.statusCode()).isEqualTo(201);
    }

    private HttpResponse<String> log(TestAccount account, Map<String, Object> body) throws Exception {
        return call("POST", "/api/v1/lifts", body, account.accessToken());
    }

    private static Map<String, Object> lift(UUID gymId, String type, String weightKg, int reps) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("gymId", gymId.toString());
        body.put("liftType", type);
        body.put("weightKg", new java.math.BigDecimal(weightKg));
        body.put("reps", reps);
        return body;
    }

    private void assertField(HttpResponse<String> response, String field) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(400);
        List<String> fields = new ArrayList<>();
        body(response).get("errors").forEach(e -> fields.add(e.get("field").asString()));
        assertThat(fields).contains(field);
    }

    private long count(UUID userId) {
        return jdbc.sql("SELECT count(*) FROM lifts WHERE user_id = :u").param("u", userId).query(Long.class).single();
    }

    private Boolean farFromGym(UUID liftId) {
        return jdbc.sql("SELECT far_from_gym FROM lifts WHERE id = :id").param("id", liftId).query(Boolean.class).single();
    }

    private UUID bestLiftAt(UUID gymId, UUID userId, LiftType type) {
        Map<String, Object> params = new HashMap<>();
        params.put("g", gymId);
        params.put("u", userId);
        params.put("t", type.name());
        return jdbc.sql("SELECT best_lift_id FROM gym_records WHERE gym_id = :g AND user_id = :u AND lift_type = :t"
                + " AND verification_status = 'UNVERIFIED'").params(params).query(UUID.class).optional().orElse(null);
    }
}
