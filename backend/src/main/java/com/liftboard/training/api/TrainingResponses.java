package com.liftboard.training.api;

import com.liftboard.training.domain.CalendarEntry;
import com.liftboard.training.domain.Exercise;
import com.liftboard.training.domain.NamedExercise;
import com.liftboard.training.domain.Routine;
import com.liftboard.training.domain.RoutineSummary;
import com.liftboard.training.domain.SetEntry;
import com.liftboard.training.domain.Workout;
import com.liftboard.training.domain.WorkoutDraft;
import com.liftboard.training.service.TrainingViews.ExerciseList;
import com.liftboard.training.service.TrainingViews.MonthOfWorkouts;
import com.liftboard.training.service.TrainingViews.RoutineList;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Response bodies of the workout tracker. Weights are always in kilograms. */
public final class TrainingResponses {

    private TrainingResponses() {
    }

    /**
     * An exercise you can put in a routine.
     *
     * @param id the exercise
     * @param name its name
     * @param builtIn whether it is on the starter list; only your own can be deleted
     */
    @Schema(name = "Exercise")
    public record ExerciseResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean builtIn) {

        static ExerciseResponse from(Exercise e) {
            return new ExerciseResponse(e.id(), e.name(), e.builtIn());
        }
    }

    /**
     * The exercises you can pick.
     *
     * @param exercises built-in and your own, by name
     * @param ownCount how many you added
     * @param ownLimit how many you can add in all
     */
    @Schema(name = "ExerciseList")
    public record ExerciseListResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<ExerciseResponse> exercises,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int ownCount,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int ownLimit) {

        static ExerciseListResponse from(ExerciseList list) {
            return new ExerciseListResponse(list.exercises().stream().map(ExerciseResponse::from).toList(),
                    list.ownCount(), list.ownLimit());
        }
    }

    /**
     * One set.
     *
     * @param weightKg the weight in kilograms
     * @param reps the reps; 0 in a workout means skipped
     */
    @Schema(name = "WorkoutSet")
    public record SetResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal weightKg,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int reps) {

        static SetResponse from(SetEntry s) {
            return new SetResponse(s.weightKg(), s.reps());
        }
    }

    /**
     * An exercise with its sets.
     *
     * @param exerciseId the exercise; missing in a past workout once the exercise was deleted
     * @param name its name
     * @param sets its sets, in order
     */
    @Schema(name = "ExerciseSets")
    public record ExerciseSetsResponse(
            UUID exerciseId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<SetResponse> sets) {

        static ExerciseSetsResponse from(NamedExercise e) {
            return new ExerciseSetsResponse(e.exerciseId(), e.name(), e.sets().stream().map(SetResponse::from).toList());
        }

        static List<ExerciseSetsResponse> all(List<NamedExercise> exercises) {
            return exercises.stream().map(ExerciseSetsResponse::from).toList();
        }
    }

    /**
     * A routine: a template of exercises with planned sets.
     *
     * @param id the routine
     * @param name its name
     * @param exercises its exercises, in order
     * @param updatedAt when it last changed
     */
    @Schema(name = "Routine")
    public record RoutineResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<ExerciseSetsResponse> exercises,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant updatedAt) {

        static RoutineResponse from(Routine r) {
            return new RoutineResponse(r.id(), r.name(), ExerciseSetsResponse.all(r.exercises()), r.updatedAt());
        }
    }

    /**
     * A routine in the list.
     *
     * @param id the routine
     * @param name its name
     * @param exerciseNames its exercises' names, in order
     * @param setCount how many sets it plans
     * @param lastDoneOn the day of the latest workout from it; missing if never done
     */
    @Schema(name = "RoutineSummary")
    public record RoutineSummaryResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> exerciseNames,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int setCount,
            LocalDate lastDoneOn) {

        static RoutineSummaryResponse from(RoutineSummary r) {
            return new RoutineSummaryResponse(r.id(), r.name(), r.exerciseNames(), r.setCount(), r.lastDoneOn());
        }
    }

    /**
     * Your routines and how many you can have.
     *
     * @param routines your routines, oldest first
     * @param limit how many routines you can have: 4 free, 50 with Premium
     * @param premium whether you have Premium
     */
    @Schema(name = "RoutineList")
    public record RoutineListResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<RoutineSummaryResponse> routines,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int limit,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean premium) {

        static RoutineListResponse from(RoutineList list) {
            return new RoutineListResponse(list.routines().stream().map(RoutineSummaryResponse::from).toList(),
                    list.limit(), list.premium());
        }
    }

    /**
     * A workout to fill in, started from a routine.
     *
     * @param routineId the routine
     * @param name its name
     * @param exercises its exercises, each set starting with last time's numbers where there are any
     */
    @Schema(name = "WorkoutDraft")
    public record WorkoutDraftResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID routineId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<ExerciseSetsResponse> exercises) {

        static WorkoutDraftResponse from(WorkoutDraft d) {
            return new WorkoutDraftResponse(d.routineId(), d.name(), ExerciseSetsResponse.all(d.exercises()));
        }
    }

    /**
     * A finished workout.
     *
     * @param id the workout
     * @param routineId the routine it came from; missing once that routine was deleted
     * @param name the routine's name when it was saved
     * @param performedOn your calendar day
     * @param exercises what you lifted, in order
     */
    @Schema(name = "Workout")
    public record WorkoutResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            UUID routineId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate performedOn,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<ExerciseSetsResponse> exercises) {

        static WorkoutResponse from(Workout w) {
            return new WorkoutResponse(w.id(), w.routineId(), w.name(), w.performedOn(),
                    ExerciseSetsResponse.all(w.exercises()));
        }
    }

    /**
     * Your workouts on one day.
     *
     * @param date the day
     * @param workouts the workouts, in the order they were saved
     */
    @Schema(name = "WorkoutDay")
    public record WorkoutDayResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate date,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<WorkoutResponse> workouts) {
    }

    /**
     * A workout on the calendar.
     *
     * @param id the workout
     * @param name its name
     * @param performedOn its day
     */
    @Schema(name = "CalendarWorkout")
    public record CalendarWorkoutResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate performedOn) {

        static CalendarWorkoutResponse from(CalendarEntry e) {
            return new CalendarWorkoutResponse(e.id(), e.name(), e.performedOn());
        }
    }

    /**
     * Your workouts in one month.
     *
     * @param month the month, as YYYY-MM
     * @param workouts the workouts by day
     */
    @Schema(name = "WorkoutCalendar")
    public record CalendarResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "2026-12") String month,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<CalendarWorkoutResponse> workouts) {

        static CalendarResponse from(MonthOfWorkouts m) {
            return new CalendarResponse(m.month().toString(),
                    m.workouts().stream().map(CalendarWorkoutResponse::from).toList());
        }
    }
}
