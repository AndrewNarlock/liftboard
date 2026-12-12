package com.liftboard.training.api;

import com.liftboard.training.domain.PlannedExercise;
import com.liftboard.training.domain.SetEntry;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Request bodies of the workout tracker. Weights are always in kilograms; the app converts. */
public final class TrainingRequests {

    private TrainingRequests() {
    }

    /**
     * A new exercise for your list.
     *
     * @param name 1 to 40 characters, not already in your list
     */
    @Schema(name = "CreateExerciseRequest")
    public record CreateExercise(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "Cable Fly") @NotNull @Size(max = 200)
            String name) {
    }

    /**
     * One set.
     *
     * @param weightKg 0 to 1000, at most 2 decimals; 0 for a body-weight exercise
     * @param reps 1 to 100 in a routine; 0 to 100 in a workout, where 0 means skipped
     */
    @Schema(name = "SetInput")
    public record SetInput(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "60")
            @NotNull @DecimalMin("0") @DecimalMax("1000") @Digits(integer = 4, fraction = 2) BigDecimal weightKg,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "8") @NotNull @Min(0) @Max(100)
            Integer reps) {

        SetEntry toEntry() {
            return new SetEntry(weightKg, reps);
        }
    }

    /**
     * An exercise and its sets.
     *
     * @param exerciseId a built-in exercise or one of yours
     * @param sets 1 to 10 sets
     */
    @Schema(name = "ExerciseInput")
    public record ExerciseInput(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull UUID exerciseId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull @Size(min = 1, max = 10)
            List<@Valid @NotNull SetInput> sets) {

        PlannedExercise toPlanned() {
            return new PlannedExercise(exerciseId, sets.stream().map(SetInput::toEntry).toList());
        }
    }

    /**
     * A routine to make or change.
     *
     * @param name 1 to 40 characters
     * @param exercises 1 to 20 exercises, in order
     */
    @Schema(name = "SaveRoutineRequest")
    public record SaveRoutine(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "Push Day") @NotNull @Size(max = 200)
            String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull @Size(min = 1, max = 20)
            List<@Valid @NotNull ExerciseInput> exercises) {

        List<PlannedExercise> planned() {
            return exercises.stream().map(ExerciseInput::toPlanned).toList();
        }
    }

    /**
     * A finished workout to save.
     *
     * @param routineId the routine it was done from
     * @param performedOn your calendar day, from 2000-01-01 to today
     * @param exercises 1 to 20 exercises, in order, with what you lifted
     */
    @Schema(name = "SaveWorkoutRequest")
    public record SaveWorkout(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull UUID routineId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "2026-12-07") @NotNull LocalDate performedOn,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull @Size(min = 1, max = 20)
            List<@Valid @NotNull ExerciseInput> exercises) {

        List<PlannedExercise> planned() {
            return exercises.stream().map(ExerciseInput::toPlanned).toList();
        }
    }

    /**
     * The sets of one exercise of a saved workout.
     *
     * @param sets 1 to 10 sets
     */
    @Schema(name = "WorkoutSetsInput")
    public record SetsInput(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull @Size(min = 1, max = 10)
            List<@Valid @NotNull SetInput> sets) {
    }

    /**
     * Changes to a saved workout: its day and its sets. The exercises stay the same.
     *
     * @param performedOn your calendar day
     * @param exercises the sets of each of the workout's exercises, in its order
     */
    @Schema(name = "UpdateWorkoutRequest")
    public record UpdateWorkout(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "2026-12-07") @NotNull LocalDate performedOn,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull @Size(min = 1, max = 20)
            List<@Valid @NotNull SetsInput> exercises) {

        List<List<SetEntry>> sets() {
            return exercises.stream().map(e -> e.sets().stream().map(SetInput::toEntry).toList()).toList();
        }
    }
}
