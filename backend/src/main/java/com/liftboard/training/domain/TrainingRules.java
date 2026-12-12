package com.liftboard.training.domain;

import com.liftboard.common.error.FieldViolation;
import com.liftboard.common.text.Text;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The workout tracker's rules, with no database (docs/PLAN.md section 19): sizes, ranges, the
 * routine limit and how a workout is filled in from the last one.
 */
public final class TrainingRules {

    /** Longest routine or exercise name. */
    public static final int MAX_NAME_LENGTH = 40;
    /** Most exercises in one routine or workout. */
    public static final int MAX_EXERCISES = 20;
    /** Most sets of one exercise. */
    public static final int MAX_SETS = 10;
    /** Most exercises one user can add to the starter list. */
    public static final int MAX_CUSTOM_EXERCISES = 100;
    /** Most workouts saved on one calendar day. */
    public static final int MAX_WORKOUTS_PER_DAY = 10;
    /** Heaviest weight in kilograms. */
    public static final BigDecimal MAX_WEIGHT_KG = new BigDecimal("1000");
    /** Most reps in a set. */
    public static final int MAX_REPS = 100;
    /** The earliest day a workout can be saved on. */
    public static final LocalDate EARLIEST_DAY = LocalDate.of(2000, 1, 1);

    private TrainingRules() {
    }

    /**
     * Cleans a routine or exercise name: control characters removed, spaces trimmed.
     *
     * @param raw the typed name, may be {@code null}
     * @return the cleaned name, or {@code null} if nothing is left
     */
    public static String cleanName(String raw) {
        return Text.singleLine(raw);
    }

    /**
     * Checks a name that has been cleaned with {@link #cleanName}.
     *
     * @param field the field to blame
     * @param name the cleaned name
     * @return the problems, empty if it is fine
     */
    public static List<FieldViolation> nameProblems(String field, String name) {
        if (name == null) {
            return List.of(new FieldViolation(field, "must not be blank"));
        }
        if (name.codePointCount(0, name.length()) > MAX_NAME_LENGTH) {
            return List.of(new FieldViolation(field, "must be at most " + MAX_NAME_LENGTH + " characters"));
        }
        return List.of();
    }

    /**
     * Checks a routine's exercises: 1 to {@value #MAX_EXERCISES} exercises, each with 1 to
     * {@value #MAX_SETS} sets of 1 to {@value #MAX_REPS} reps and 0 to 1000 kg.
     *
     * @param exercises the exercises
     * @return the problems, empty if they are fine
     */
    public static List<FieldViolation> routineProblems(List<PlannedExercise> exercises) {
        return exerciseProblems(exercises == null ? List.of() : exercises.stream().map(PlannedExercise::sets).toList(),
                1);
    }

    /**
     * Checks what was lifted in a workout: like a routine, except a set may have zero reps (skipped).
     *
     * @param setsPerExercise the sets of each exercise, in order
     * @return the problems, empty if they are fine
     */
    public static List<FieldViolation> workoutProblems(List<List<SetEntry>> setsPerExercise) {
        return exerciseProblems(setsPerExercise == null ? List.of() : setsPerExercise, 0);
    }

    private static List<FieldViolation> exerciseProblems(List<List<SetEntry>> setsPerExercise, int minReps) {
        List<FieldViolation> problems = new ArrayList<>();
        if (setsPerExercise.isEmpty() || setsPerExercise.size() > MAX_EXERCISES) {
            problems.add(new FieldViolation("exercises", "must have 1 to " + MAX_EXERCISES + " exercises"));
            return problems;
        }
        for (int i = 0; i < setsPerExercise.size(); i++) {
            List<SetEntry> sets = setsPerExercise.get(i);
            String at = "exercises[" + i + "].sets";
            if (sets == null || sets.isEmpty() || sets.size() > MAX_SETS) {
                problems.add(new FieldViolation(at, "must have 1 to " + MAX_SETS + " sets"));
                continue;
            }
            for (int j = 0; j < sets.size(); j++) {
                SetEntry set = sets.get(j);
                if (!weightAllowed(set.weightKg())) {
                    problems.add(new FieldViolation(at + "[" + j + "].weightKg",
                            "must be 0 to 1000 kg with at most 2 decimals"));
                }
                if (set.reps() < minReps || set.reps() > MAX_REPS) {
                    problems.add(new FieldViolation(at + "[" + j + "].reps", "must be " + minReps + " to " + MAX_REPS));
                }
            }
        }
        return problems;
    }

    private static boolean weightAllowed(BigDecimal weightKg) {
        return weightKg != null && weightKg.signum() >= 0 && weightKg.compareTo(MAX_WEIGHT_KG) <= 0
                && weightKg.stripTrailingZeros().scale() <= 2;
    }

    /**
     * Returns whether a workout can be saved on a day: not before {@link #EARLIEST_DAY} and not after
     * tomorrow in UTC, which covers every time zone's today.
     *
     * @param day the day the phone sent
     * @param todayUtc today's date in UTC
     * @return {@code true} if it is allowed
     */
    public static boolean dayAllowed(LocalDate day, LocalDate todayUtc) {
        return day != null && !day.isBefore(EARLIEST_DAY) && !day.isAfter(todayUtc.plusDays(1));
    }

    /**
     * How many routines a user can have.
     *
     * @param premium whether the user has Premium, decided on the server
     * @param freeLimit the limit for free accounts
     * @param premiumLimit the limit for Premium accounts
     * @return the limit
     */
    public static int routineLimit(boolean premium, int freeLimit, int premiumLimit) {
        return premium ? premiumLimit : freeLimit;
    }

    /**
     * Fills in a workout from a routine and the last workout saved from it. The routine decides the
     * exercises and how many sets each has. Each set starts with the weight and reps of the same set
     * of the same exercise last time, when that set was done (more than zero reps); otherwise with
     * the routine's numbers. An exercise that is in the routine twice is matched in order.
     *
     * @param routine the routine's exercises with the planned sets
     * @param last the exercises of the last workout from this routine, empty if there was none
     * @return the exercises with their starting numbers
     */
    public static List<NamedExercise> draft(List<NamedExercise> routine, List<NamedExercise> last) {
        Map<UUID, List<NamedExercise>> lastById = new HashMap<>();
        for (NamedExercise done : last) {
            if (done.exerciseId() != null) {
                lastById.computeIfAbsent(done.exerciseId(), id -> new ArrayList<>()).add(done);
            }
        }
        Map<UUID, Integer> seen = new HashMap<>();
        List<NamedExercise> drafted = new ArrayList<>(routine.size());
        for (NamedExercise planned : routine) {
            int occurrence = seen.merge(planned.exerciseId(), 1, Integer::sum) - 1;
            List<NamedExercise> matches = lastById.getOrDefault(planned.exerciseId(), List.of());
            List<SetEntry> previous = occurrence < matches.size() ? matches.get(occurrence).sets() : List.of();
            List<SetEntry> sets = new ArrayList<>(planned.sets().size());
            for (int j = 0; j < planned.sets().size(); j++) {
                SetEntry before = j < previous.size() ? previous.get(j) : null;
                sets.add(before != null && before.reps() > 0 ? before : planned.sets().get(j));
            }
            drafted.add(new NamedExercise(planned.exerciseId(), planned.name(), sets));
        }
        return drafted;
    }
}
