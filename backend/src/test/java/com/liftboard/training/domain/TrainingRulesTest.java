package com.liftboard.training.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.liftboard.common.error.FieldViolation;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The tracker's rules: names, sizes, ranges, allowed days, the routine limit and the draft. */
class TrainingRulesTest {

    private static final UUID BENCH = UUID.randomUUID();
    private static final UUID ROW = UUID.randomUUID();

    private static SetEntry set(String kg, int reps) {
        return new SetEntry(new BigDecimal(kg), reps);
    }

    private static PlannedExercise planned(SetEntry... sets) {
        return new PlannedExercise(BENCH, List.of(sets));
    }

    private static List<String> fields(List<FieldViolation> problems) {
        return problems.stream().map(FieldViolation::field).toList();
    }

    @Test
    void namesAreTrimmedAndUpTo40Characters() {
        assertThat(TrainingRules.cleanName("  Push Day \u0000 ")).isEqualTo("Push Day");
        assertThat(TrainingRules.cleanName("   ")).isNull();
        assertThat(TrainingRules.nameProblems("name", null)).extracting(FieldViolation::message)
                .containsExactly("must not be blank");
        assertThat(TrainingRules.nameProblems("name", "a".repeat(40))).isEmpty();
        assertThat(TrainingRules.nameProblems("name", "a".repeat(41))).hasSize(1);
        // Characters, not UTF-16 units: 40 emoji fit.
        assertThat(TrainingRules.nameProblems("name", "💪".repeat(40))).isEmpty();
    }

    @Test
    void aRoutineNeedsOneToTwentyExercisesWithOneToTenSets() {
        assertThat(TrainingRules.routineProblems(List.of(planned(set("60", 8))))).isEmpty();
        assertThat(fields(TrainingRules.routineProblems(List.of()))).containsExactly("exercises");
        assertThat(fields(TrainingRules.routineProblems(null))).containsExactly("exercises");
        assertThat(fields(TrainingRules.routineProblems(Collections.nCopies(21, planned(set("60", 8))))))
                .containsExactly("exercises");
        assertThat(TrainingRules.routineProblems(Collections.nCopies(20, planned(set("60", 8))))).isEmpty();

        assertThat(fields(TrainingRules.routineProblems(List.of(planned())))).containsExactly("exercises[0].sets");
        SetEntry[] eleven = Collections.nCopies(11, set("60", 8)).toArray(SetEntry[]::new);
        assertThat(fields(TrainingRules.routineProblems(List.of(planned(eleven))))).containsExactly("exercises[0].sets");
        SetEntry[] ten = Collections.nCopies(10, set("60", 8)).toArray(SetEntry[]::new);
        assertThat(TrainingRules.routineProblems(List.of(planned(ten)))).isEmpty();
    }

    @Test
    void weightsAreZeroTo1000KgWithTwoDecimalsAndRoutineRepsAreOneTo100() {
        assertThat(TrainingRules.routineProblems(List.of(planned(set("0", 10), set("1000", 1), set("82.25", 100)))))
                .isEmpty();
        List<FieldViolation> problems = TrainingRules.routineProblems(List.of(planned(
                set("-1", 5), set("1000.01", 5), set("60.125", 5), set("60", 0), set("60", 101))));
        assertThat(fields(problems)).containsExactly(
                "exercises[0].sets[0].weightKg",
                "exercises[0].sets[1].weightKg",
                "exercises[0].sets[2].weightKg",
                "exercises[0].sets[3].reps",
                "exercises[0].sets[4].reps");
        // Trailing zeros do not count as decimals.
        assertThat(TrainingRules.routineProblems(List.of(planned(set("60.500", 5))))).isEmpty();
    }

    @Test
    void aWorkoutSetMayHaveZeroRepsForSkipped() {
        assertThat(TrainingRules.workoutProblems(List.of(List.of(set("60", 0), set("60", 8))))).isEmpty();
        assertThat(fields(TrainingRules.workoutProblems(List.of(List.of(set("60", -1)))))).containsExactly(
                "exercises[0].sets[0].reps");
        assertThat(fields(TrainingRules.workoutProblems(List.of()))).containsExactly("exercises");
    }

    @Test
    void aWorkoutCanBeOnAnyDayFrom2000ToTomorrowInUtc() {
        LocalDate today = LocalDate.of(2026, 12, 7);
        assertThat(TrainingRules.dayAllowed(LocalDate.of(2000, 1, 1), today)).isTrue();
        assertThat(TrainingRules.dayAllowed(LocalDate.of(1999, 12, 31), today)).isFalse();
        assertThat(TrainingRules.dayAllowed(today, today)).isTrue();
        // Already today east of UTC.
        assertThat(TrainingRules.dayAllowed(today.plusDays(1), today)).isTrue();
        assertThat(TrainingRules.dayAllowed(today.plusDays(2), today)).isFalse();
        assertThat(TrainingRules.dayAllowed(null, today)).isFalse();
    }

    @Test
    void premiumRaisesTheRoutineLimit() {
        assertThat(TrainingRules.routineLimit(false, 4, 50)).isEqualTo(4);
        assertThat(TrainingRules.routineLimit(true, 4, 50)).isEqualTo(50);
    }

    @Test
    void aDraftWithNoLastWorkoutIsTheRoutine() {
        List<NamedExercise> routine = List.of(new NamedExercise(BENCH, "Bench Press", List.of(set("60", 8))));

        assertThat(TrainingRules.draft(routine, List.of())).isEqualTo(routine);
    }

    @Test
    void aDraftStartsFromLastTimesNumbersWhereThoseSetsWereDone() {
        List<NamedExercise> routine = List.of(
                new NamedExercise(BENCH, "Bench Press", List.of(set("60", 8), set("60", 8), set("60", 8))),
                new NamedExercise(ROW, "Barbell Row", List.of(set("50", 10))));
        List<NamedExercise> last = List.of(
                // Only two sets last time, and the second was skipped.
                new NamedExercise(BENCH, "Bench Press", List.of(set("65", 8), set("65", 0))),
                new NamedExercise(ROW, "Barbell Row", List.of(set("55", 10), set("55", 9))));

        List<NamedExercise> draft = TrainingRules.draft(routine, last);

        assertThat(draft.get(0).sets()).containsExactly(set("65", 8), set("60", 8), set("60", 8));
        // The routine decides how many sets: the extra set from last time is not carried over.
        assertThat(draft.get(1).sets()).containsExactly(set("55", 10));
        assertThat(draft).extracting(NamedExercise::name).containsExactly("Bench Press", "Barbell Row");
    }

    @Test
    void anExerciseInTheRoutineTwiceIsMatchedInOrderAndDeletedOnesAreIgnored() {
        List<NamedExercise> routine = List.of(
                new NamedExercise(BENCH, "Bench Press", List.of(set("100", 3))),
                new NamedExercise(ROW, "Barbell Row", List.of(set("50", 10))),
                new NamedExercise(BENCH, "Bench Press", List.of(set("60", 12))));
        List<NamedExercise> last = List.of(
                new NamedExercise(null, "Old exercise", List.of(set("10", 10))),
                new NamedExercise(BENCH, "Bench Press", List.of(set("105", 3))),
                new NamedExercise(BENCH, "Bench Press", List.of(set("62.5", 12))));

        List<NamedExercise> draft = TrainingRules.draft(routine, last);

        assertThat(draft.get(0).sets()).containsExactly(set("105", 3));
        assertThat(draft.get(1).sets()).containsExactly(set("50", 10));
        assertThat(draft.get(2).sets()).containsExactly(set("62.5", 12));
    }
}
