package com.liftboard.training.repository;

import com.liftboard.training.domain.CalendarEntry;
import com.liftboard.training.domain.Exercise;
import com.liftboard.training.domain.NamedExercise;
import com.liftboard.training.domain.Routine;
import com.liftboard.training.domain.RoutineSummary;
import com.liftboard.training.domain.SetEntry;
import com.liftboard.training.domain.Workout;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Exercises, routines and workouts, in plain SQL (docs/adr/0022). Every read and write of a routine
 * or workout also takes the owner, so one user can never reach another's.
 */
@Repository
public class TrainingQueries {

    private static final String ROUTINE_SETS = """
            SELECT exercise_position, weight_kg, reps FROM routine_sets WHERE routine_id = :id
            ORDER BY exercise_position, set_position
            """;
    private static final String INSERT_ROUTINE_SET = """
            INSERT INTO routine_sets (routine_id, exercise_position, set_position, weight_kg, reps)
            VALUES (:id, :ex, :pos, :w, :r)
            """;
    private static final String INSERT_WORKOUT_SET = """
            INSERT INTO workout_sets (workout_id, exercise_position, set_position, weight_kg, reps)
            VALUES (:id, :ex, :pos, :w, :r)
            """;

    private final JdbcClient jdbc;

    /**
     * Creates the queries.
     *
     * @param jdbc the database client; it joins the caller's transaction
     */
    public TrainingQueries(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Serializes changes to one user's tracker until the transaction ends, so two requests at once
     * cannot both pass a limit.
     *
     * @param userId the user
     */
    public void lock(UUID userId) {
        jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended(:key, 0))")
                .param("key", "training:" + userId)
                .query()
                .listOfRows();
    }

    // ---- Exercises ----

    /**
     * Lists the built-in exercises and the user's own, by name.
     *
     * @param userId the user
     * @return the exercises
     */
    public List<Exercise> exercises(UUID userId) {
        return jdbc.sql("""
                SELECT id, name, user_id IS NULL AS built_in FROM exercises
                WHERE user_id IS NULL OR user_id = :u
                ORDER BY lower(name), id
                """)
                .param("u", userId)
                .query((rs, n) -> new Exercise(rs.getObject("id", UUID.class), rs.getString("name"),
                        rs.getBoolean("built_in")))
                .list();
    }

    /**
     * Counts the exercises the user added.
     *
     * @param userId the user
     * @return how many
     */
    public int countOwnExercises(UUID userId) {
        return jdbc.sql("SELECT count(*) FROM exercises WHERE user_id = :u")
                .param("u", userId).query(Integer.class).single();
    }

    /**
     * Returns whether a name is already in the user's list, built-in or their own, case ignored.
     *
     * @param userId the user
     * @param name the name
     * @return {@code true} if it is taken
     */
    public boolean exerciseNameTaken(UUID userId, String name) {
        return jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM exercises
                               WHERE (user_id IS NULL OR user_id = :u) AND lower(name) = lower(:name))
                """)
                .param("u", userId).param("name", name).query(Boolean.class).single();
    }

    /**
     * Adds an exercise to the user's list.
     *
     * @param id the new exercise
     * @param userId the user
     * @param name its name
     * @param now the time
     */
    public void insertExercise(UUID id, UUID userId, String name, Instant now) {
        jdbc.sql("INSERT INTO exercises (id, user_id, name, created_at) VALUES (:id, :u, :name, :now)")
                .param("id", id).param("u", userId).param("name", name).param("now", utc(now))
                .update();
    }

    /**
     * Returns whether the user added this exercise (built-in ones never count).
     *
     * @param userId the user
     * @param exerciseId the exercise
     * @return {@code true} if it is theirs
     */
    public boolean ownsExercise(UUID userId, UUID exerciseId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM exercises WHERE id = :id AND user_id = :u)")
                .param("id", exerciseId).param("u", userId).query(Boolean.class).single();
    }

    /**
     * Returns whether any routine uses an exercise.
     *
     * @param exerciseId the exercise
     * @return {@code true} if it is in a routine
     */
    public boolean exerciseInUse(UUID exerciseId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM routine_exercises WHERE exercise_id = :id)")
                .param("id", exerciseId).query(Boolean.class).single();
    }

    /**
     * Deletes one of the user's exercises. Past workouts keep its name.
     *
     * @param userId the user
     * @param exerciseId the exercise
     * @return how many rows were deleted: 0 or 1
     */
    public int deleteExercise(UUID userId, UUID exerciseId) {
        return jdbc.sql("DELETE FROM exercises WHERE id = :id AND user_id = :u")
                .param("id", exerciseId).param("u", userId).update();
    }

    /**
     * Looks up the names of exercises the user may use: built-in ones and their own.
     *
     * @param userId the user
     * @param ids the exercises
     * @return the name of each one found; unknown ids and other users' exercises are missing
     */
    public Map<UUID, String> usableExerciseNames(UUID userId, Collection<UUID> ids) {
        Map<UUID, String> names = new HashMap<>();
        if (ids.isEmpty()) {
            return names;
        }
        jdbc.sql("SELECT id, name FROM exercises WHERE id IN (:ids) AND (user_id IS NULL OR user_id = :u)")
                .param("ids", ids).param("u", userId)
                .query((ResultSet rs) -> {
                    names.put(rs.getObject("id", UUID.class), rs.getString("name"));
                });
        return names;
    }

    // ---- Routines ----

    /**
     * Counts the user's routines.
     *
     * @param userId the user
     * @return how many
     */
    public int countRoutines(UUID userId) {
        return jdbc.sql("SELECT count(*) FROM routines WHERE user_id = :u")
                .param("u", userId).query(Integer.class).single();
    }

    /**
     * Lists the user's routines, oldest first, with their exercise names, set count and last workout.
     *
     * @param userId the user
     * @return the routines
     */
    public List<RoutineSummary> routines(UUID userId) {
        record Header(UUID id, String name, int setCount, LocalDate lastDoneOn) {
        }
        List<Header> headers = jdbc.sql("""
                SELECT r.id, r.name,
                       (SELECT count(*) FROM routine_sets s WHERE s.routine_id = r.id) AS set_count,
                       (SELECT max(w.performed_on) FROM workouts w WHERE w.routine_id = r.id) AS last_done_on
                FROM routines r
                WHERE r.user_id = :u
                ORDER BY r.created_at, r.id
                """)
                .param("u", userId)
                .query((rs, n) -> new Header(rs.getObject("id", UUID.class), rs.getString("name"),
                        rs.getInt("set_count"), rs.getObject("last_done_on", LocalDate.class)))
                .list();
        Map<UUID, List<String>> names = new HashMap<>();
        jdbc.sql("""
                SELECT re.routine_id, e.name FROM routine_exercises re
                JOIN routines r ON r.id = re.routine_id
                JOIN exercises e ON e.id = re.exercise_id
                WHERE r.user_id = :u
                ORDER BY re.routine_id, re.position
                """)
                .param("u", userId)
                .query((ResultSet rs) -> {
                    names.computeIfAbsent(rs.getObject("routine_id", UUID.class), k -> new ArrayList<>())
                            .add(rs.getString("name"));
                });
        return headers.stream()
                .map(h -> new RoutineSummary(h.id(), h.name(), names.getOrDefault(h.id(), List.of()), h.setCount(),
                        h.lastDoneOn()))
                .toList();
    }

    /**
     * Lists the ids of all the user's routines, oldest first. Used by the data export.
     *
     * @param userId the user
     * @return the ids
     */
    public List<UUID> routineIds(UUID userId) {
        return jdbc.sql("SELECT id FROM routines WHERE user_id = :u ORDER BY created_at, id")
                .param("u", userId).query(UUID.class).list();
    }

    /**
     * Finds one of the user's routines with its exercises and sets.
     *
     * @param userId the user
     * @param routineId the routine
     * @return the routine, or empty if there is none or it belongs to someone else
     */
    public Optional<Routine> routine(UUID userId, UUID routineId) {
        record Header(String name, Instant updatedAt) {
        }
        Optional<Header> header = jdbc.sql("SELECT name, updated_at FROM routines WHERE id = :id AND user_id = :u")
                .param("id", routineId).param("u", userId)
                .query((rs, n) -> new Header(rs.getString("name"), instant(rs, "updated_at")))
                .optional();
        if (header.isEmpty()) {
            return Optional.empty();
        }
        Map<Integer, List<SetEntry>> sets = routineSets(routineId);
        List<NamedExercise> exercises = jdbc.sql("""
                SELECT re.position, re.exercise_id, e.name FROM routine_exercises re
                JOIN exercises e ON e.id = re.exercise_id
                WHERE re.routine_id = :id
                ORDER BY re.position
                """)
                .param("id", routineId)
                .query((rs, n) -> new NamedExercise(rs.getObject("exercise_id", UUID.class), rs.getString("name"),
                        sets.getOrDefault(rs.getInt("position"), List.of())))
                .list();
        return Optional.of(new Routine(routineId, header.get().name(), exercises, header.get().updatedAt()));
    }

    /**
     * Adds a routine with no exercises yet; {@link #replaceRoutineExercises} fills it.
     *
     * @param id the new routine
     * @param userId the owner
     * @param name its name
     * @param now the time
     */
    public void insertRoutine(UUID id, UUID userId, String name, Instant now) {
        jdbc.sql("""
                INSERT INTO routines (id, user_id, name, created_at, updated_at) VALUES (:id, :u, :name, :now, :now)
                """)
                .param("id", id).param("u", userId).param("name", name).param("now", utc(now))
                .update();
    }

    /**
     * Renames one of the user's routines and marks it changed.
     *
     * @param userId the owner
     * @param routineId the routine
     * @param name the new name
     * @param now the time
     * @return how many rows changed: 0 if it is not theirs
     */
    public int updateRoutine(UUID userId, UUID routineId, String name, Instant now) {
        return jdbc.sql("UPDATE routines SET name = :name, updated_at = :now WHERE id = :id AND user_id = :u")
                .param("name", name).param("now", utc(now)).param("id", routineId).param("u", userId)
                .update();
    }

    /**
     * Replaces a routine's exercises and sets. The caller has checked that the routine is the user's
     * and that every exercise is one they may use.
     *
     * @param routineId the routine
     * @param exercises the exercises with their sets, in order
     */
    public void replaceRoutineExercises(UUID routineId, List<NamedExercise> exercises) {
        jdbc.sql("DELETE FROM routine_exercises WHERE routine_id = :id").param("id", routineId).update();
        for (int i = 0; i < exercises.size(); i++) {
            NamedExercise exercise = exercises.get(i);
            jdbc.sql("INSERT INTO routine_exercises (routine_id, position, exercise_id) VALUES (:id, :pos, :ex)")
                    .param("id", routineId).param("pos", i).param("ex", exercise.exerciseId())
                    .update();
            insertSets(INSERT_ROUTINE_SET, routineId, i, exercise.sets());
        }
    }

    /**
     * Deletes one of the user's routines. Workouts saved from it stay, under its old name.
     *
     * @param userId the owner
     * @param routineId the routine
     * @return how many rows were deleted: 0 or 1
     */
    public int deleteRoutine(UUID userId, UUID routineId) {
        return jdbc.sql("DELETE FROM routines WHERE id = :id AND user_id = :u")
                .param("id", routineId).param("u", userId).update();
    }

    // ---- Workouts ----

    /**
     * Counts the user's workouts on one day.
     *
     * @param userId the user
     * @param day the day
     * @return how many
     */
    public int countWorkoutsOn(UUID userId, LocalDate day) {
        return jdbc.sql("SELECT count(*) FROM workouts WHERE user_id = :u AND performed_on = :d")
                .param("u", userId).param("d", day).query(Integer.class).single();
    }

    /**
     * Finds the latest workout saved from a routine: the latest day, then the latest saved.
     *
     * @param userId the owner
     * @param routineId the routine
     * @return the workout, or empty if the routine was never done
     */
    public Optional<Workout> lastWorkoutOf(UUID userId, UUID routineId) {
        return jdbc.sql("""
                SELECT id FROM workouts WHERE user_id = :u AND routine_id = :r
                ORDER BY performed_on DESC, created_at DESC LIMIT 1
                """)
                .param("u", userId).param("r", routineId)
                .query(UUID.class)
                .optional()
                .flatMap(id -> workout(userId, id));
    }

    /**
     * Finds one of the user's workouts.
     *
     * @param userId the owner
     * @param workoutId the workout
     * @return the workout, or empty if there is none or it belongs to someone else
     */
    public Optional<Workout> workout(UUID userId, UUID workoutId) {
        List<Workout> found = workouts(userId, List.of(workoutId));
        return found.isEmpty() ? Optional.empty() : Optional.of(found.getFirst());
    }

    /**
     * Lists the user's workouts on one day, in the order they were saved.
     *
     * @param userId the owner
     * @param day the day
     * @return the workouts
     */
    public List<Workout> workoutsOn(UUID userId, LocalDate day) {
        List<UUID> ids = jdbc.sql("""
                SELECT id FROM workouts WHERE user_id = :u AND performed_on = :d ORDER BY created_at, id
                """)
                .param("u", userId).param("d", day).query(UUID.class).list();
        return workouts(userId, ids);
    }

    /**
     * Lists the ids of all the user's workouts, newest day first. Used by the data export.
     *
     * @param userId the owner
     * @return the ids
     */
    public List<UUID> workoutIds(UUID userId) {
        return jdbc.sql("SELECT id FROM workouts WHERE user_id = :u ORDER BY performed_on DESC, created_at DESC")
                .param("u", userId).query(UUID.class).list();
    }

    /**
     * Loads several of the user's workouts with their exercises and sets, in the given order.
     *
     * @param userId the owner; workouts of anyone else are left out
     * @param ids the workouts
     * @return the workouts found
     */
    public List<Workout> workouts(UUID userId, List<UUID> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        record Header(UUID routineId, String name, LocalDate performedOn) {
        }
        Map<UUID, Header> headers = new HashMap<>();
        jdbc.sql("SELECT id, routine_id, name, performed_on FROM workouts WHERE id IN (:ids) AND user_id = :u")
                .param("ids", ids).param("u", userId)
                .query((ResultSet rs) -> {
                    headers.put(rs.getObject("id", UUID.class), new Header(rs.getObject("routine_id", UUID.class),
                            rs.getString("name"), rs.getObject("performed_on", LocalDate.class)));
                });
        if (headers.isEmpty()) {
            return List.of();
        }
        Map<UUID, Map<Integer, List<SetEntry>>> sets = new HashMap<>();
        jdbc.sql("""
                SELECT workout_id, exercise_position, weight_kg, reps FROM workout_sets
                WHERE workout_id IN (:ids)
                ORDER BY workout_id, exercise_position, set_position
                """)
                .param("ids", headers.keySet())
                .query((ResultSet rs) -> {
                    sets.computeIfAbsent(rs.getObject("workout_id", UUID.class), k -> new HashMap<>())
                            .computeIfAbsent(rs.getInt("exercise_position"), k -> new ArrayList<>())
                            .add(new SetEntry(rs.getBigDecimal("weight_kg"), rs.getInt("reps")));
                });
        Map<UUID, List<NamedExercise>> exercises = new HashMap<>();
        jdbc.sql("""
                SELECT workout_id, position, exercise_id, exercise_name FROM workout_exercises
                WHERE workout_id IN (:ids)
                ORDER BY workout_id, position
                """)
                .param("ids", headers.keySet())
                .query((ResultSet rs) -> {
                    UUID workoutId = rs.getObject("workout_id", UUID.class);
                    List<SetEntry> exerciseSets = sets.getOrDefault(workoutId, Map.of())
                            .getOrDefault(rs.getInt("position"), List.of());
                    exercises.computeIfAbsent(workoutId, k -> new ArrayList<>())
                            .add(new NamedExercise(rs.getObject("exercise_id", UUID.class),
                                    rs.getString("exercise_name"), exerciseSets));
                });
        List<Workout> found = new ArrayList<>();
        for (UUID id : ids) {
            Header h = headers.get(id);
            if (h != null) {
                found.add(new Workout(id, h.routineId(), h.name(), h.performedOn(),
                        exercises.getOrDefault(id, List.of())));
            }
        }
        return found;
    }

    /**
     * Lists the user's workouts between two days, for the calendar.
     *
     * @param userId the owner
     * @param from the first day
     * @param to the last day, included
     * @return the workouts by day, then in the order they were saved
     */
    public List<CalendarEntry> calendar(UUID userId, LocalDate from, LocalDate to) {
        return jdbc.sql("""
                SELECT id, name, performed_on FROM workouts
                WHERE user_id = :u AND performed_on BETWEEN :from AND :to
                ORDER BY performed_on, created_at, id
                """)
                .param("u", userId).param("from", from).param("to", to)
                .query((rs, n) -> new CalendarEntry(rs.getObject("id", UUID.class), rs.getString("name"),
                        rs.getObject("performed_on", LocalDate.class)))
                .list();
    }

    /**
     * Saves a workout with its exercises and sets.
     *
     * @param id the new workout
     * @param userId the owner
     * @param routineId the routine it came from
     * @param name the routine's name
     * @param day the day
     * @param exercises what was lifted, with each exercise's name
     * @param now the time
     */
    public void insertWorkout(UUID id, UUID userId, UUID routineId, String name, LocalDate day,
            List<NamedExercise> exercises, Instant now) {
        jdbc.sql("""
                INSERT INTO workouts (id, user_id, routine_id, name, performed_on, created_at, updated_at)
                VALUES (:id, :u, :r, :name, :d, :now, :now)
                """)
                .param("id", id).param("u", userId).param("r", routineId).param("name", name).param("d", day)
                .param("now", utc(now))
                .update();
        for (int i = 0; i < exercises.size(); i++) {
            NamedExercise exercise = exercises.get(i);
            jdbc.sql("""
                    INSERT INTO workout_exercises (workout_id, position, exercise_id, exercise_name)
                    VALUES (:id, :pos, :ex, :name)
                    """)
                    .param("id", id).param("pos", i).param("ex", exercise.exerciseId()).param("name", exercise.name())
                    .update();
            insertSets(INSERT_WORKOUT_SET, id, i, exercise.sets());
        }
    }

    /**
     * Changes the day and the sets of one of the user's workouts. Its exercises stay as they are.
     *
     * @param userId the owner
     * @param workoutId the workout
     * @param day the new day
     * @param setsPerExercise the new sets of each exercise, in the workout's order
     * @param now the time
     * @return how many workouts changed: 0 if it is not theirs
     */
    public int updateWorkout(UUID userId, UUID workoutId, LocalDate day, List<List<SetEntry>> setsPerExercise,
            Instant now) {
        int changed = jdbc.sql("""
                UPDATE workouts SET performed_on = :d, updated_at = :now WHERE id = :id AND user_id = :u
                """)
                .param("d", day).param("now", utc(now)).param("id", workoutId).param("u", userId)
                .update();
        if (changed == 0) {
            return 0;
        }
        jdbc.sql("DELETE FROM workout_sets WHERE workout_id = :id").param("id", workoutId).update();
        for (int i = 0; i < setsPerExercise.size(); i++) {
            insertSets(INSERT_WORKOUT_SET, workoutId, i, setsPerExercise.get(i));
        }
        return changed;
    }

    /**
     * Deletes one of the user's workouts.
     *
     * @param userId the owner
     * @param workoutId the workout
     * @return how many rows were deleted: 0 or 1
     */
    public int deleteWorkout(UUID userId, UUID workoutId) {
        return jdbc.sql("DELETE FROM workouts WHERE id = :id AND user_id = :u")
                .param("id", workoutId).param("u", userId).update();
    }

    /**
     * Deletes everything the user stored in the tracker: workouts, then routines, then exercises.
     *
     * @param userId the user
     */
    public void deleteAllForUser(UUID userId) {
        jdbc.sql("DELETE FROM workouts WHERE user_id = :u").param("u", userId).update();
        jdbc.sql("DELETE FROM routines WHERE user_id = :u").param("u", userId).update();
        jdbc.sql("DELETE FROM exercises WHERE user_id = :u").param("u", userId).update();
    }

    // ---- Helpers ----

    private Map<Integer, List<SetEntry>> routineSets(UUID routineId) {
        Map<Integer, List<SetEntry>> sets = new LinkedHashMap<>();
        jdbc.sql(ROUTINE_SETS)
                .param("id", routineId)
                .query((ResultSet rs) -> {
                    sets.computeIfAbsent(rs.getInt("exercise_position"), k -> new ArrayList<>())
                            .add(new SetEntry(rs.getBigDecimal("weight_kg"), rs.getInt("reps")));
                });
        return sets;
    }

    private void insertSets(String insertSql, UUID ownerId, int exercisePosition, List<SetEntry> sets) {
        for (int j = 0; j < sets.size(); j++) {
            SetEntry set = sets.get(j);
            jdbc.sql(insertSql)
                    .param("id", ownerId).param("ex", exercisePosition).param("pos", j)
                    .param("w", set.weightKg()).param("r", set.reps())
                    .update();
        }
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        return rs.getObject(column, OffsetDateTime.class).toInstant();
    }
}
