package com.liftboard.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * The workout tracker end to end (docs/PLAN.md section 19, docs/adr/0022): exercises, routines with
 * the free limit, workouts on the calendar, the draft from last time, ownership on every object, and
 * the data export and account deletion.
 */
class TrainingIT extends SocialTestSupport {

    /** Built-in exercises from the V11 migration. */
    private static final String BENCH = "00000000-0000-7000-8000-000000000101";
    private static final String SQUAT = "00000000-0000-7000-8000-000000000106";
    private static final String ROW = "00000000-0000-7000-8000-000000000116";

    private static final LocalDate TODAY = LocalDate.now(ZoneOffset.UTC);

    private static Map<String, Object> set(String kg, int reps) {
        Map<String, Object> set = new LinkedHashMap<>();
        set.put("weightKg", new BigDecimal(kg));
        set.put("reps", reps);
        return set;
    }

    private static Map<String, Object> exercise(String id, List<Map<String, Object>> sets) {
        Map<String, Object> exercise = new LinkedHashMap<>();
        exercise.put("exerciseId", id);
        exercise.put("sets", sets);
        return exercise;
    }

    private static Map<String, Object> routineBody(String name, List<Map<String, Object>> exercises) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", name);
        body.put("exercises", exercises);
        return body;
    }

    private static Map<String, Object> pushDay() {
        return routineBody("Push Day", List.of(
                exercise(BENCH, List.of(set("60", 8), set("60", 8))),
                exercise(SQUAT, List.of(set("80", 5)))));
    }

    private static Map<String, Object> workoutBody(String routineId, LocalDate day, List<Map<String, Object>> exercises) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("routineId", routineId);
        body.put("performedOn", day.toString());
        body.put("exercises", exercises);
        return body;
    }

    private JsonNode created(TestAccount who, String path, Object body) throws Exception {
        HttpResponse<String> response = call("POST", path, body, who.accessToken());
        assertThat(response.statusCode()).as(path + " " + response.body()).isEqualTo(201);
        return body(response);
    }

    private String createRoutine(TestAccount who, Map<String, Object> body) throws Exception {
        return created(who, "/api/v1/users/me/routines", body).get("id").asString();
    }

    /** A JSON field that is missing or null. */
    private static boolean absent(JsonNode node) {
        return node == null || node.isNull();
    }

    private static List<String> names(JsonNode items) {
        List<String> names = new ArrayList<>();
        items.forEach(item -> names.add(item.get("name").asString()));
        return names;
    }

    private static List<String> setsOf(JsonNode exercise) {
        List<String> sets = new ArrayList<>();
        exercise.get("sets").forEach(s -> sets.add(s.get("weightKg").decimalValue().stripTrailingZeros().toPlainString()
                + "x" + s.get("reps").asInt()));
        return sets;
    }

    private int rows(String table, UUID userId) {
        String sql = switch (table) {
            case "workouts" -> "SELECT count(*) FROM workouts WHERE user_id = :u";
            case "routines" -> "SELECT count(*) FROM routines WHERE user_id = :u";
            case "exercises" -> "SELECT count(*) FROM exercises WHERE user_id = :u";
            default -> throw new IllegalArgumentException(table);
        };
        return jdbc.sql(sql).param("u", userId).query(Integer.class).single();
    }

    @Test
    void theExerciseListHasTheStarterListAndYourOwn() throws Exception {
        TestAccount me = signUp();

        JsonNode list = read(me, "/api/v1/users/me/exercises");
        assertThat(names(list.get("exercises"))).contains("Bench Press", "Squat", "Deadlift");
        assertThat(list.get("ownCount").asInt()).isZero();
        assertThat(list.get("ownLimit").asInt()).isEqualTo(100);

        JsonNode fly = created(me, "/api/v1/users/me/exercises", Map.of("name", "  Cable Fly "));
        assertThat(fly.get("name").asString()).isEqualTo("Cable Fly");
        assertThat(fly.get("builtIn").asBoolean()).isFalse();

        JsonNode after = read(me, "/api/v1/users/me/exercises");
        assertThat(after.get("ownCount").asInt()).isEqualTo(1);
        assertThat(names(after.get("exercises"))).contains("Cable Fly");
        // Sorted by name, case ignored.
        List<String> sorted = names(after.get("exercises"));
        assertThat(sorted).isSortedAccordingTo(String.CASE_INSENSITIVE_ORDER);

        // Names must be new to the list, built-in ones included, case ignored.
        assertThat(call("POST", "/api/v1/users/me/exercises", Map.of("name", "cable fly"), me.accessToken())
                .statusCode()).isEqualTo(409);
        assertThat(call("POST", "/api/v1/users/me/exercises", Map.of("name", "BENCH PRESS"), me.accessToken())
                .statusCode()).isEqualTo(409);
        HttpResponse<String> blank = call("POST", "/api/v1/users/me/exercises", Map.of("name", "  "), me.accessToken());
        assertThat(blank.statusCode()).isEqualTo(400);
        assertThat(body(blank).get("code").asString()).isEqualTo("VALIDATION_FAILED");
        assertThat(call("POST", "/api/v1/users/me/exercises", Map.of("name", "x".repeat(41)), me.accessToken())
                .statusCode()).isEqualTo(400);

        // Another lifter never sees it, and can use the same name.
        TestAccount other = signUp();
        assertThat(names(read(other, "/api/v1/users/me/exercises").get("exercises"))).doesNotContain("Cable Fly");
        created(other, "/api/v1/users/me/exercises", Map.of("name", "Cable Fly"));
    }

    @Test
    void onlyYourOwnUnusedExercisesCanBeDeleted() throws Exception {
        TestAccount me = signUp();
        TestAccount other = signUp();
        String fly = created(me, "/api/v1/users/me/exercises", Map.of("name", "Cable Fly")).get("id").asString();

        assertThat(call("DELETE", "/api/v1/users/me/exercises/" + BENCH, null, me.accessToken()).statusCode())
                .isEqualTo(404);
        assertThat(call("DELETE", "/api/v1/users/me/exercises/" + fly, null, other.accessToken()).statusCode())
                .isEqualTo(404);
        // Nobody else can put it in a routine either.
        HttpResponse<String> borrowed = call("POST", "/api/v1/users/me/routines",
                routineBody("Borrowed", List.of(exercise(fly, List.of(set("20", 12))))), other.accessToken());
        assertThat(borrowed.statusCode()).isEqualTo(400);
        assertThat(borrowed.body()).contains("exercises[0].exerciseId");

        String routine = createRoutine(me, routineBody("Chest", List.of(exercise(fly, List.of(set("20", 12))))));
        assertThat(call("DELETE", "/api/v1/users/me/exercises/" + fly, null, me.accessToken()).statusCode())
                .isEqualTo(409);

        // Saved workouts keep the name after the exercise is gone.
        String workout = created(me, "/api/v1/users/me/workouts", workoutBody(routine, TODAY,
                List.of(exercise(fly, List.of(set("22.5", 12)))))).get("id").asString();
        call("PUT", "/api/v1/users/me/routines/" + routine,
                routineBody("Chest", List.of(exercise(BENCH, List.of(set("60", 8))))), me.accessToken());
        assertThat(call("DELETE", "/api/v1/users/me/exercises/" + fly, null, me.accessToken()).statusCode())
                .isEqualTo(204);
        JsonNode kept = read(me, "/api/v1/users/me/workouts/" + workout).get("exercises").get(0);
        assertThat(kept.get("name").asString()).isEqualTo("Cable Fly");
        assertThat(absent(kept.get("exerciseId"))).isTrue();
    }

    @Test
    void routinesAreSavedChangedListedAndDeleted() throws Exception {
        TestAccount me = signUp();

        JsonNode routine = created(me, "/api/v1/users/me/routines", pushDay());
        String id = routine.get("id").asString();
        assertThat(routine.get("name").asString()).isEqualTo("Push Day");
        assertThat(names(routine.get("exercises"))).containsExactly("Bench Press", "Squat");
        assertThat(setsOf(routine.get("exercises").get(0))).containsExactly("60x8", "60x8");

        JsonNode changed = body(call("PUT", "/api/v1/users/me/routines/" + id, routineBody("Push Day B", List.of(
                exercise(ROW, List.of(set("50", 10))),
                exercise(BENCH, List.of(set("62.5", 6), set("62.5", 6), set("62.5", 6))))), me.accessToken()));
        assertThat(changed.get("name").asString()).isEqualTo("Push Day B");
        assertThat(names(changed.get("exercises"))).containsExactly("Barbell Row", "Bench Press");
        assertThat(setsOf(changed.get("exercises").get(1))).containsExactly("62.5x6", "62.5x6", "62.5x6");
        assertThat(read(me, "/api/v1/users/me/routines/" + id)).isEqualTo(changed);

        JsonNode list = read(me, "/api/v1/users/me/routines");
        assertThat(list.get("limit").asInt()).isEqualTo(4);
        assertThat(list.get("premium").asBoolean()).isFalse();
        JsonNode summary = list.get("routines").get(0);
        assertThat(summary.get("exerciseNames").toString()).isEqualTo("[\"Barbell Row\",\"Bench Press\"]");
        assertThat(summary.get("setCount").asInt()).isEqualTo(4);
        assertThat(absent(summary.get("lastDoneOn"))).isTrue();

        // Values out of range are refused with the field named.
        HttpResponse<String> bad = call("POST", "/api/v1/users/me/routines",
                routineBody("Bad", List.of(exercise(BENCH, List.of(set("60", 0))))), me.accessToken());
        assertThat(bad.statusCode()).isEqualTo(400);
        assertThat(bad.body()).contains("exercises[0].sets[0].reps");
        assertThat(call("POST", "/api/v1/users/me/routines", routineBody("Empty", List.of()), me.accessToken())
                .statusCode()).isEqualTo(400);

        assertThat(call("DELETE", "/api/v1/users/me/routines/" + id, null, me.accessToken()).statusCode())
                .isEqualTo(204);
        assertThat(status(me, "/api/v1/users/me/routines/" + id)).isEqualTo(404);
        assertThat(read(me, "/api/v1/users/me/routines").get("routines")).isEmpty();
    }

    @Test
    void freeAccountsCanHaveFourRoutines() throws Exception {
        TestAccount me = signUp();
        String first = null;
        for (int i = 1; i <= 4; i++) {
            String id = createRoutine(me, routineBody("Routine " + i, List.of(exercise(BENCH, List.of(set("60", 8))))));
            first = first == null ? id : first;
        }

        HttpResponse<String> fifth = call("POST", "/api/v1/users/me/routines", pushDay(), me.accessToken());
        assertThat(fifth.statusCode()).isEqualTo(409);
        assertThat(body(fifth).get("detail").asString()).contains("4 routines");

        // Deleting one makes room again.
        call("DELETE", "/api/v1/users/me/routines/" + first, null, me.accessToken());
        createRoutine(me, pushDay());
        assertThat(read(me, "/api/v1/users/me/routines").get("routines")).hasSize(4);
    }

    @Test
    void anotherLiftersRoutinesAndWorkoutsLookLikeTheyDoNotExist() throws Exception {
        TestAccount me = signUp();
        TestAccount other = signUp();
        String routine = createRoutine(me, pushDay());
        String workout = created(me, "/api/v1/users/me/workouts", workoutBody(routine, TODAY, List.of(
                exercise(BENCH, List.of(set("60", 8)))))).get("id").asString();

        assertThat(status(other, "/api/v1/users/me/routines/" + routine)).isEqualTo(404);
        assertThat(status(other, "/api/v1/users/me/routines/" + routine + "/draft")).isEqualTo(404);
        assertThat(call("PUT", "/api/v1/users/me/routines/" + routine, pushDay(), other.accessToken()).statusCode())
                .isEqualTo(404);
        assertThat(call("DELETE", "/api/v1/users/me/routines/" + routine, null, other.accessToken()).statusCode())
                .isEqualTo(404);
        assertThat(call("POST", "/api/v1/users/me/workouts", workoutBody(routine, TODAY, List.of(
                exercise(BENCH, List.of(set("60", 8))))), other.accessToken()).statusCode()).isEqualTo(404);

        assertThat(status(other, "/api/v1/users/me/workouts/" + workout)).isEqualTo(404);
        Map<String, Object> update = Map.of("performedOn", TODAY.toString(),
                "exercises", List.of(Map.of("sets", List.of(set("1", 1)))));
        assertThat(call("PUT", "/api/v1/users/me/workouts/" + workout, update, other.accessToken()).statusCode())
                .isEqualTo(404);
        assertThat(call("DELETE", "/api/v1/users/me/workouts/" + workout, null, other.accessToken()).statusCode())
                .isEqualTo(404);
        assertThat(read(other, "/api/v1/users/me/workouts?date=" + TODAY).get("workouts")).isEmpty();
        assertThat(read(other, "/api/v1/users/me/workouts/calendar?month=" + TODAY.toString().substring(0, 7))
                .get("workouts")).isEmpty();
        assertThat(read(other, "/api/v1/users/me/routines").get("routines")).isEmpty();

        // Still all there for the owner.
        assertThat(status(me, "/api/v1/users/me/workouts/" + workout)).isEqualTo(200);
        assertThat(status(me, "/api/v1/users/me/routines/" + routine)).isEqualTo(200);
    }

    @Test
    void aWorkoutGoesOnTheCalendarAndTheNextOneStartsFromIt() throws Exception {
        TestAccount me = signUp();
        String routine = createRoutine(me, pushDay());

        // The first draft is the routine itself.
        JsonNode first = read(me, "/api/v1/users/me/routines/" + routine + "/draft");
        assertThat(first.get("name").asString()).isEqualTo("Push Day");
        assertThat(setsOf(first.get("exercises").get(0))).containsExactly("60x8", "60x8");

        LocalDate day = TODAY.minusDays(1);
        JsonNode saved = created(me, "/api/v1/users/me/workouts", workoutBody(routine, day, List.of(
                exercise(BENCH, List.of(set("65", 8), set("65", 0))),
                exercise(SQUAT, List.of(set("85", 5))))));
        assertThat(saved.get("name").asString()).isEqualTo("Push Day");
        assertThat(saved.get("routineId").asString()).isEqualTo(routine);
        assertThat(saved.get("performedOn").asString()).isEqualTo(day.toString());
        assertThat(setsOf(saved.get("exercises").get(0))).containsExactly("65x8", "65x0");

        // Last time's numbers, except the skipped set, which falls back to the routine.
        JsonNode next = read(me, "/api/v1/users/me/routines/" + routine + "/draft");
        assertThat(setsOf(next.get("exercises").get(0))).containsExactly("65x8", "60x8");
        assertThat(setsOf(next.get("exercises").get(1))).containsExactly("85x5");

        JsonNode calendar = read(me, "/api/v1/users/me/workouts/calendar?month=" + day.toString().substring(0, 7));
        assertThat(calendar.get("month").asString()).isEqualTo(day.toString().substring(0, 7));
        assertThat(calendar.get("workouts")).hasSize(1);
        assertThat(calendar.get("workouts").get(0).get("performedOn").asString()).isEqualTo(day.toString());
        assertThat(calendar.get("workouts").get(0).get("name").asString()).isEqualTo("Push Day");

        JsonNode dayView = read(me, "/api/v1/users/me/workouts?date=" + day);
        assertThat(dayView.get("date").asString()).isEqualTo(day.toString());
        assertThat(dayView.get("workouts")).hasSize(1);
        assertThat(dayView.get("workouts").get(0)).isEqualTo(saved);

        JsonNode summary = read(me, "/api/v1/users/me/routines").get("routines").get(0);
        assertThat(summary.get("lastDoneOn").asString()).isEqualTo(day.toString());

        // Another month is empty.
        assertThat(read(me, "/api/v1/users/me/workouts/calendar?month=2001-01").get("workouts")).isEmpty();
    }

    @Test
    void aWorkoutCanBeChangedMovedAndDeleted() throws Exception {
        TestAccount me = signUp();
        String routine = createRoutine(me, pushDay());
        String workout = created(me, "/api/v1/users/me/workouts", workoutBody(routine, TODAY, List.of(
                exercise(BENCH, List.of(set("60", 8))),
                exercise(SQUAT, List.of(set("80", 5)))))).get("id").asString();

        LocalDate moved = TODAY.minusDays(3);
        Map<String, Object> update = Map.of("performedOn", moved.toString(), "exercises", List.of(
                Map.of("sets", List.of(set("62.5", 8), set("62.5", 7))),
                Map.of("sets", List.of(set("82.5", 5)))));
        JsonNode changed = body(call("PUT", "/api/v1/users/me/workouts/" + workout, update, me.accessToken()));
        assertThat(changed.get("performedOn").asString()).isEqualTo(moved.toString());
        assertThat(names(changed.get("exercises"))).containsExactly("Bench Press", "Squat");
        assertThat(setsOf(changed.get("exercises").get(0))).containsExactly("62.5x8", "62.5x7");
        assertThat(read(me, "/api/v1/users/me/workouts?date=" + TODAY).get("workouts")).isEmpty();

        // The exercises stay the same, so the sets of each must be given.
        HttpResponse<String> missing = call("PUT", "/api/v1/users/me/workouts/" + workout, Map.of(
                "performedOn", moved.toString(), "exercises", List.of(Map.of("sets", List.of(set("60", 8))))),
                me.accessToken());
        assertThat(missing.statusCode()).isEqualTo(400);

        // Deleting the routine keeps the workout, under the routine's name.
        call("DELETE", "/api/v1/users/me/routines/" + routine, null, me.accessToken());
        JsonNode kept = read(me, "/api/v1/users/me/workouts/" + workout);
        assertThat(kept.get("name").asString()).isEqualTo("Push Day");
        assertThat(absent(kept.get("routineId"))).isTrue();

        assertThat(call("DELETE", "/api/v1/users/me/workouts/" + workout, null, me.accessToken()).statusCode())
                .isEqualTo(204);
        assertThat(status(me, "/api/v1/users/me/workouts/" + workout)).isEqualTo(404);
    }

    @Test
    void workoutDaysAndMonthsAreChecked() throws Exception {
        TestAccount me = signUp();
        String routine = createRoutine(me, pushDay());
        List<Map<String, Object>> lifted = List.of(exercise(BENCH, List.of(set("60", 8))));

        assertThat(call("POST", "/api/v1/users/me/workouts", workoutBody(routine, TODAY.plusDays(2), lifted),
                me.accessToken()).statusCode()).isEqualTo(400);
        assertThat(call("POST", "/api/v1/users/me/workouts", workoutBody(routine, LocalDate.of(1999, 12, 31), lifted),
                me.accessToken()).statusCode()).isEqualTo(400);
        assertThat(status(me, "/api/v1/users/me/workouts/calendar?month=2026-13")).isEqualTo(400);
        assertThat(status(me, "/api/v1/users/me/workouts/calendar?month=december")).isEqualTo(400);
        assertThat(status(me, "/api/v1/users/me/workouts?date=yesterday")).isEqualTo(400);

        // At most 10 a day.
        LocalDate day = TODAY.minusDays(10);
        for (int i = 0; i < 10; i++) {
            created(me, "/api/v1/users/me/workouts", workoutBody(routine, day, lifted));
        }
        HttpResponse<String> eleventh = call("POST", "/api/v1/users/me/workouts", workoutBody(routine, day, lifted),
                me.accessToken());
        assertThat(eleventh.statusCode()).isEqualTo(400);
        assertThat(eleventh.body()).contains("performedOn");
        assertThat(read(me, "/api/v1/users/me/workouts?date=" + day).get("workouts")).hasSize(10);
    }

    @Test
    void theTrackerIsInTheDataExportAndGoesWithTheAccount() throws Exception {
        TestAccount me = signUp();
        String fly = created(me, "/api/v1/users/me/exercises", Map.of("name", "Cable Fly")).get("id").asString();
        String routine = createRoutine(me, routineBody("Chest", List.of(exercise(fly, List.of(set("20", 12))))));
        created(me, "/api/v1/users/me/workouts", workoutBody(routine, TODAY, List.of(
                exercise(fly, List.of(set("22.5", 12))))));

        JsonNode training = read(me, "/api/v1/users/me/export").get("other").get("training");
        assertThat(names(training.get("exercises"))).containsExactly("Cable Fly");
        assertThat(names(training.get("routines"))).containsExactly("Chest");
        assertThat(names(training.get("workouts"))).containsExactly("Chest");

        assertThat(call("DELETE", "/api/v1/users/me", null, me.accessToken()).statusCode()).isEqualTo(204);
        assertThat(rows("workouts", me.id())).isZero();
        assertThat(rows("routines", me.id())).isZero();
        assertThat(rows("exercises", me.id())).isZero();
    }
}
