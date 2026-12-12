package com.liftboard.training.service;

import com.liftboard.common.account.PremiumStatus;
import com.liftboard.common.error.ApiException;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.common.error.FieldViolation;
import com.liftboard.common.id.Ids;
import com.liftboard.training.domain.CalendarEntry;
import com.liftboard.training.domain.Exercise;
import com.liftboard.training.domain.NamedExercise;
import com.liftboard.training.domain.PlannedExercise;
import com.liftboard.training.domain.Routine;
import com.liftboard.training.domain.SetEntry;
import com.liftboard.training.domain.TrainingRules;
import com.liftboard.training.domain.Workout;
import com.liftboard.training.domain.WorkoutDraft;
import com.liftboard.training.repository.TrainingQueries;
import com.liftboard.training.service.TrainingViews.ExerciseList;
import com.liftboard.training.service.TrainingViews.MonthOfWorkouts;
import com.liftboard.training.service.TrainingViews.RoutineList;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The workout tracker (docs/PLAN.md section 19): saved exercises, routines and workouts. The user
 * always comes from the access token, and every routine, workout and own exercise is found by its
 * owner too, so another user's look the same as ones that do not exist.
 */
@Service
public class TrainingService {

    private final TrainingQueries queries;
    private final PremiumStatus premium;
    private final TrainingProperties properties;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param queries tracker data
     * @param premium who has Premium, for the routine limit
     * @param properties the routine limits
     * @param clock the application clock
     */
    public TrainingService(TrainingQueries queries, PremiumStatus premium, TrainingProperties properties, Clock clock) {
        this.queries = queries;
        this.premium = premium;
        this.properties = properties;
        this.clock = clock;
    }

    // ---- Exercises ----

    /**
     * Lists the exercises the user can pick: the built-in ones and their own.
     *
     * @param userId the caller
     * @return the exercises and how many more they can add
     */
    @Transactional(readOnly = true)
    public ExerciseList exercises(UUID userId) {
        List<Exercise> all = queries.exercises(userId);
        int own = (int) all.stream().filter(e -> !e.builtIn()).count();
        return new ExerciseList(all, own, TrainingRules.MAX_CUSTOM_EXERCISES);
    }

    /**
     * Adds an exercise to the user's list.
     *
     * @param userId the caller
     * @param rawName the name as typed
     * @return the new exercise
     * @throws ApiException {@code VALIDATION_FAILED} for a blank or long name; {@code CONFLICT} if
     *     the name is already in their list or they have {@value TrainingRules#MAX_CUSTOM_EXERCISES}
     *     exercises of their own
     */
    @Transactional
    public Exercise createExercise(UUID userId, String rawName) {
        String name = TrainingRules.cleanName(rawName);
        reject("The exercise was not accepted.", TrainingRules.nameProblems("name", name));
        queries.lock(userId);
        if (queries.countOwnExercises(userId) >= TrainingRules.MAX_CUSTOM_EXERCISES) {
            throw new ApiException(ErrorCode.CONFLICT, "You can add up to " + TrainingRules.MAX_CUSTOM_EXERCISES
                    + " exercises. Delete one to add another.");
        }
        if (queries.exerciseNameTaken(userId, name)) {
            throw new ApiException(ErrorCode.CONFLICT, "You already have an exercise called " + name + ".");
        }
        UUID id = Ids.newId(clock);
        queries.insertExercise(id, userId, name, clock.instant());
        return new Exercise(id, name, false);
    }

    /**
     * Deletes one of the user's own exercises. Past workouts keep its name.
     *
     * @param userId the caller
     * @param exerciseId the exercise
     * @throws ApiException {@code NOT_FOUND} if it is not one of theirs (built-in ones cannot be
     *     deleted); {@code CONFLICT} while a routine still uses it
     */
    @Transactional
    public void deleteExercise(UUID userId, UUID exerciseId) {
        queries.lock(userId);
        if (!queries.ownsExercise(userId, exerciseId)) {
            throw new ApiException(ErrorCode.NOT_FOUND, "Exercise not found.");
        }
        if (queries.exerciseInUse(exerciseId)) {
            throw new ApiException(ErrorCode.CONFLICT,
                    "This exercise is in one of your routines. Take it out of the routine first.");
        }
        queries.deleteExercise(userId, exerciseId);
    }

    // ---- Routines ----

    /**
     * Lists the user's routines with their routine limit.
     *
     * @param userId the caller
     * @return the routines, oldest first
     */
    @Transactional(readOnly = true)
    public RoutineList routines(UUID userId) {
        boolean isPremium = premium.isPremium(userId);
        return new RoutineList(queries.routines(userId), routineLimit(isPremium), isPremium);
    }

    /**
     * Returns one of the user's routines.
     *
     * @param userId the caller
     * @param routineId the routine
     * @return the routine
     * @throws ApiException {@code NOT_FOUND} if it is not one of theirs
     */
    @Transactional(readOnly = true)
    public Routine routine(UUID userId, UUID routineId) {
        return queries.routine(userId, routineId).orElseThrow(TrainingService::routineNotFound);
    }

    /**
     * Makes a new routine, within the user's routine limit (4 free, 50 with Premium).
     *
     * @param userId the caller
     * @param rawName the name as typed
     * @param exercises its exercises with planned sets
     * @return the new routine
     * @throws ApiException {@code VALIDATION_FAILED} for a bad name, size, value or exercise;
     *     {@code CONFLICT} at the routine limit
     */
    @Transactional
    public Routine createRoutine(UUID userId, String rawName, List<PlannedExercise> exercises) {
        String name = TrainingRules.cleanName(rawName);
        checkRoutine(name, exercises);
        queries.lock(userId);
        boolean isPremium = premium.isPremium(userId);
        int limit = routineLimit(isPremium);
        if (queries.countRoutines(userId) >= limit) {
            throw new ApiException(ErrorCode.CONFLICT, isPremium
                    ? "You have " + limit + " routines, the most allowed. Delete one to make another."
                    : "Free accounts can have " + limit + " routines. Delete one to make another.");
        }
        List<NamedExercise> named = withNames(userId, exercises, true);
        UUID id = Ids.newId(clock);
        queries.insertRoutine(id, userId, name, clock.instant());
        queries.replaceRoutineExercises(id, named);
        return routine(userId, id);
    }

    /**
     * Changes one of the user's routines. Workouts already saved from it do not change.
     *
     * @param userId the caller
     * @param routineId the routine
     * @param rawName the name as typed
     * @param exercises its exercises with planned sets
     * @return the routine afterwards
     * @throws ApiException {@code VALIDATION_FAILED} for a bad name, size, value or exercise;
     *     {@code NOT_FOUND} if it is not one of theirs
     */
    @Transactional
    public Routine updateRoutine(UUID userId, UUID routineId, String rawName, List<PlannedExercise> exercises) {
        String name = TrainingRules.cleanName(rawName);
        checkRoutine(name, exercises);
        queries.lock(userId);
        List<NamedExercise> named = withNames(userId, exercises, true);
        if (queries.updateRoutine(userId, routineId, name, clock.instant()) == 0) {
            throw routineNotFound();
        }
        queries.replaceRoutineExercises(routineId, named);
        return routine(userId, routineId);
    }

    /**
     * Deletes one of the user's routines. Workouts saved from it stay on the calendar.
     *
     * @param userId the caller
     * @param routineId the routine
     * @throws ApiException {@code NOT_FOUND} if it is not one of theirs
     */
    @Transactional
    public void deleteRoutine(UUID userId, UUID routineId) {
        if (queries.deleteRoutine(userId, routineId) == 0) {
            throw routineNotFound();
        }
    }

    /**
     * Starts a workout from a routine: its exercises and sets, with last time's numbers where there
     * are any.
     *
     * @param userId the caller
     * @param routineId the routine
     * @return the workout to fill in
     * @throws ApiException {@code NOT_FOUND} if it is not one of theirs
     */
    @Transactional(readOnly = true)
    public WorkoutDraft draft(UUID userId, UUID routineId) {
        Routine routine = routine(userId, routineId);
        List<NamedExercise> last = queries.lastWorkoutOf(userId, routineId).map(Workout::exercises).orElse(List.of());
        return new WorkoutDraft(routine.id(), routine.name(), TrainingRules.draft(routine.exercises(), last));
    }

    // ---- Workouts ----

    /**
     * Saves a finished workout from one of the user's routines on a calendar day.
     *
     * @param userId the caller
     * @param routineId the routine it was done from
     * @param day the lifter's calendar day
     * @param exercises what was lifted
     * @return the saved workout
     * @throws ApiException {@code VALIDATION_FAILED} for a bad day, size, value or exercise, or
     *     after {@value TrainingRules#MAX_WORKOUTS_PER_DAY} workouts on that day; {@code NOT_FOUND}
     *     if the routine is not one of theirs
     */
    @Transactional
    public Workout saveWorkout(UUID userId, UUID routineId, LocalDate day, List<PlannedExercise> exercises) {
        checkDay(day);
        reject("The workout was not accepted.", TrainingRules.workoutProblems(setsOf(exercises)));
        queries.lock(userId);
        Routine routine = routine(userId, routineId);
        if (queries.countWorkoutsOn(userId, day) >= TrainingRules.MAX_WORKOUTS_PER_DAY) {
            throw invalid("performedOn", "at most " + TrainingRules.MAX_WORKOUTS_PER_DAY + " workouts a day");
        }
        List<NamedExercise> named = withNames(userId, exercises, false);
        UUID id = Ids.newId(clock);
        queries.insertWorkout(id, userId, routine.id(), routine.name(), day, named, clock.instant());
        return workout(userId, id);
    }

    /**
     * Changes the day and the sets of one of the user's workouts. Its exercises stay the same, so
     * the request must give sets for each of them, in order.
     *
     * @param userId the caller
     * @param workoutId the workout
     * @param day the lifter's calendar day
     * @param setsPerExercise the sets of each exercise
     * @return the workout afterwards
     * @throws ApiException {@code VALIDATION_FAILED} for a bad day, value or number of exercises;
     *     {@code NOT_FOUND} if it is not one of theirs
     */
    @Transactional
    public Workout updateWorkout(UUID userId, UUID workoutId, LocalDate day, List<List<SetEntry>> setsPerExercise) {
        checkDay(day);
        List<List<SetEntry>> sets = rounded(setsPerExercise);
        reject("The workout was not accepted.", TrainingRules.workoutProblems(sets));
        queries.lock(userId);
        Workout current = workout(userId, workoutId);
        if (sets.size() != current.exercises().size()) {
            throw invalid("exercises", "must give the sets of each of the workout's "
                    + current.exercises().size() + " exercises");
        }
        if (!day.equals(current.performedOn())
                && queries.countWorkoutsOn(userId, day) >= TrainingRules.MAX_WORKOUTS_PER_DAY) {
            throw invalid("performedOn", "at most " + TrainingRules.MAX_WORKOUTS_PER_DAY + " workouts a day");
        }
        queries.updateWorkout(userId, workoutId, day, sets, clock.instant());
        return workout(userId, workoutId);
    }

    /**
     * Deletes one of the user's workouts.
     *
     * @param userId the caller
     * @param workoutId the workout
     * @throws ApiException {@code NOT_FOUND} if it is not one of theirs
     */
    @Transactional
    public void deleteWorkout(UUID userId, UUID workoutId) {
        if (queries.deleteWorkout(userId, workoutId) == 0) {
            throw workoutNotFound();
        }
    }

    /**
     * Returns one of the user's workouts.
     *
     * @param userId the caller
     * @param workoutId the workout
     * @return the workout
     * @throws ApiException {@code NOT_FOUND} if it is not one of theirs
     */
    @Transactional(readOnly = true)
    public Workout workout(UUID userId, UUID workoutId) {
        return queries.workout(userId, workoutId).orElseThrow(TrainingService::workoutNotFound);
    }

    /**
     * Lists the user's workouts on one day, in the order they were saved.
     *
     * @param userId the caller
     * @param day the day
     * @return the workouts
     */
    @Transactional(readOnly = true)
    public List<Workout> workoutsOn(UUID userId, LocalDate day) {
        return queries.workoutsOn(userId, day);
    }

    /**
     * Lists the user's workouts in one month, for the calendar.
     *
     * @param userId the caller
     * @param month the month
     * @return the workouts by day
     */
    @Transactional(readOnly = true)
    public MonthOfWorkouts month(UUID userId, YearMonth month) {
        List<CalendarEntry> entries = queries.calendar(userId, month.atDay(1), month.atEndOfMonth());
        return new MonthOfWorkouts(month, entries);
    }

    // ---- Helpers ----

    private int routineLimit(boolean isPremium) {
        return TrainingRules.routineLimit(isPremium, properties.freeRoutines(), properties.premiumRoutines());
    }

    private static void checkRoutine(String name, List<PlannedExercise> exercises) {
        List<FieldViolation> problems = new ArrayList<>(TrainingRules.nameProblems("name", name));
        problems.addAll(TrainingRules.routineProblems(exercises));
        reject("The routine was not accepted.", problems);
    }

    private void checkDay(LocalDate day) {
        if (!TrainingRules.dayAllowed(day, LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC))) {
            throw invalid("performedOn", "must be a day from " + TrainingRules.EARLIEST_DAY + " to today");
        }
    }

    /**
     * Looks up each exercise's name, checking that the user may use it, and rounds the weights to
     * 2 decimals as they are stored.
     */
    private List<NamedExercise> withNames(UUID userId, List<PlannedExercise> exercises, boolean routine) {
        Map<UUID, String> names = queries.usableExerciseNames(userId,
                new HashSet<>(exercises.stream().map(PlannedExercise::exerciseId).filter(id -> id != null).toList()));
        List<NamedExercise> named = new ArrayList<>(exercises.size());
        List<FieldViolation> unknown = new ArrayList<>();
        for (int i = 0; i < exercises.size(); i++) {
            PlannedExercise exercise = exercises.get(i);
            String name = exercise.exerciseId() == null ? null : names.get(exercise.exerciseId());
            if (name == null) {
                unknown.add(new FieldViolation("exercises[" + i + "].exerciseId", "is not one of your exercises"));
            } else {
                named.add(new NamedExercise(exercise.exerciseId(), name, roundedSets(exercise.sets())));
            }
        }
        reject(routine ? "The routine was not accepted." : "The workout was not accepted.", unknown);
        return named;
    }

    private static List<List<SetEntry>> setsOf(List<PlannedExercise> exercises) {
        return exercises == null ? List.of() : exercises.stream().map(PlannedExercise::sets).toList();
    }

    private static List<List<SetEntry>> rounded(List<List<SetEntry>> setsPerExercise) {
        if (setsPerExercise == null) {
            return List.of();
        }
        return setsPerExercise.stream().map(sets -> sets == null ? null : roundedSets(sets)).toList();
    }

    private static List<SetEntry> roundedSets(List<SetEntry> sets) {
        return sets.stream()
                .map(s -> new SetEntry(s.weightKg().setScale(2, RoundingMode.HALF_UP), s.reps()))
                .toList();
    }

    private static void reject(String detail, List<FieldViolation> problems) {
        if (!problems.isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, detail, problems, null);
        }
    }

    private static ApiException invalid(String field, String message) {
        return new ApiException(ErrorCode.VALIDATION_FAILED, "The workout was not accepted.",
                List.of(new FieldViolation(field, message)), null);
    }

    private static ApiException routineNotFound() {
        return new ApiException(ErrorCode.NOT_FOUND, "Routine not found.");
    }

    private static ApiException workoutNotFound() {
        return new ApiException(ErrorCode.NOT_FOUND, "Workout not found.");
    }
}
