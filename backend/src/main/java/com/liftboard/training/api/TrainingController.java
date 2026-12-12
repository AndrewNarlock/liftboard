package com.liftboard.training.api;

import com.liftboard.common.error.ApiError;
import com.liftboard.common.web.AuthenticatedUser;
import com.liftboard.training.api.TrainingRequests.CreateExercise;
import com.liftboard.training.api.TrainingRequests.SaveRoutine;
import com.liftboard.training.api.TrainingRequests.SaveWorkout;
import com.liftboard.training.api.TrainingRequests.UpdateWorkout;
import com.liftboard.training.api.TrainingResponses.CalendarResponse;
import com.liftboard.training.api.TrainingResponses.ExerciseListResponse;
import com.liftboard.training.api.TrainingResponses.ExerciseResponse;
import com.liftboard.training.api.TrainingResponses.RoutineListResponse;
import com.liftboard.training.api.TrainingResponses.RoutineResponse;
import com.liftboard.training.api.TrainingResponses.WorkoutDayResponse;
import com.liftboard.training.api.TrainingResponses.WorkoutDraftResponse;
import com.liftboard.training.api.TrainingResponses.WorkoutResponse;
import com.liftboard.training.service.TrainingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The private workout tracker (docs/PLAN.md section 19): exercises, routines and workouts. Every
 * endpoint works on the signed-in caller's own data only; there is no way to read anyone else's.
 */
@RestController
@RequestMapping(value = "/api/v1/users/me", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Training", description = "Your private workout tracker: exercises, routines and a workout calendar")
@SecurityRequirement(name = "bearer")
@Validated
public class TrainingController {

    private static final String YEAR_MONTH = "^(20[0-9]{2}|2100)-(0[1-9]|1[0-2])$";

    private final TrainingService training;

    /**
     * Creates the controller.
     *
     * @param training the tracker
     */
    public TrainingController(TrainingService training) {
        this.training = training;
    }

    // ---- Exercises ----

    /**
     * Lists the exercises the caller can pick.
     *
     * @param caller the signed-in user
     * @return built-in exercises and the caller's own
     */
    @GetMapping("/exercises")
    @Operation(operationId = "getMyExercises", summary = "Exercises I can put in a routine",
            description = "The built-in starter list and the exercises you added, by name.")
    @ApiResponse(responseCode = "200", description = "The exercises.")
    public ExerciseListResponse exercises(AuthenticatedUser caller) {
        return ExerciseListResponse.from(training.exercises(caller.id()));
    }

    /**
     * Adds an exercise to the caller's list.
     *
     * @param caller the signed-in user
     * @param request the exercise
     * @return the new exercise
     */
    @PostMapping(value = "/exercises", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "createExercise", summary = "Add an exercise to my list",
            description = "Up to 100 of your own. The name must not already be in your list (case ignored).")
    @ApiResponse(responseCode = "201", description = "The new exercise.")
    @ApiResponse(responseCode = "400", description = "The name is blank or longer than 40 characters.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "The name is taken, or you have 100 exercises already.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public ExerciseResponse createExercise(AuthenticatedUser caller, @Valid @RequestBody CreateExercise request) {
        return ExerciseResponse.from(training.createExercise(caller.id(), request.name()));
    }

    /**
     * Deletes one of the caller's own exercises.
     *
     * @param caller the signed-in user
     * @param id the exercise
     */
    @DeleteMapping("/exercises/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deleteExercise", summary = "Delete one of my exercises",
            description = "Built-in exercises cannot be deleted. Past workouts keep the name.")
    @ApiResponse(responseCode = "204", description = "The exercise was deleted.")
    @ApiResponse(responseCode = "404", description = "No such exercise among yours.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "A routine still uses it.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public void deleteExercise(AuthenticatedUser caller, @PathVariable UUID id) {
        training.deleteExercise(caller.id(), id);
    }

    // ---- Routines ----

    /**
     * Lists the caller's routines.
     *
     * @param caller the signed-in user
     * @return the routines and the routine limit
     */
    @GetMapping("/routines")
    @Operation(operationId = "getMyRoutines", summary = "My routines",
            description = "Oldest first, with how many routines you can have (4 free, 50 with Premium).")
    @ApiResponse(responseCode = "200", description = "The routines.")
    public RoutineListResponse routines(AuthenticatedUser caller) {
        return RoutineListResponse.from(training.routines(caller.id()));
    }

    /**
     * Makes a routine.
     *
     * @param caller the signed-in user
     * @param request the routine
     * @return the new routine
     */
    @PostMapping(value = "/routines", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "createRoutine", summary = "Make a routine",
            description = "1 to 20 exercises with 1 to 10 planned sets each. Free accounts can have 4 routines, "
                    + "Premium accounts 50.")
    @ApiResponse(responseCode = "201", description = "The new routine.")
    @ApiResponse(responseCode = "400", description = "A value was not accepted, or an exercise is not yours.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "You are at your routine limit.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public RoutineResponse createRoutine(AuthenticatedUser caller, @Valid @RequestBody SaveRoutine request) {
        return RoutineResponse.from(training.createRoutine(caller.id(), request.name(), request.planned()));
    }

    /**
     * Returns one of the caller's routines.
     *
     * @param caller the signed-in user
     * @param id the routine
     * @return the routine
     */
    @GetMapping("/routines/{id}")
    @Operation(operationId = "getRoutine", summary = "One of my routines")
    @ApiResponse(responseCode = "200", description = "The routine.")
    @ApiResponse(responseCode = "404", description = "No such routine among yours.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public RoutineResponse routine(AuthenticatedUser caller, @PathVariable UUID id) {
        return RoutineResponse.from(training.routine(caller.id(), id));
    }

    /**
     * Changes one of the caller's routines.
     *
     * @param caller the signed-in user
     * @param id the routine
     * @param request the routine as it should be
     * @return the routine afterwards
     */
    @PutMapping(value = "/routines/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "updateRoutine", summary = "Change one of my routines",
            description = "Replaces its name, exercises and sets. Workouts already saved from it do not change.")
    @ApiResponse(responseCode = "200", description = "The routine afterwards.")
    @ApiResponse(responseCode = "400", description = "A value was not accepted, or an exercise is not yours.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No such routine among yours.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public RoutineResponse updateRoutine(AuthenticatedUser caller, @PathVariable UUID id,
            @Valid @RequestBody SaveRoutine request) {
        return RoutineResponse.from(training.updateRoutine(caller.id(), id, request.name(), request.planned()));
    }

    /**
     * Deletes one of the caller's routines.
     *
     * @param caller the signed-in user
     * @param id the routine
     */
    @DeleteMapping("/routines/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deleteRoutine", summary = "Delete one of my routines",
            description = "Workouts saved from it stay on the calendar.")
    @ApiResponse(responseCode = "204", description = "The routine was deleted.")
    @ApiResponse(responseCode = "404", description = "No such routine among yours.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public void deleteRoutine(AuthenticatedUser caller, @PathVariable UUID id) {
        training.deleteRoutine(caller.id(), id);
    }

    /**
     * Starts a workout from one of the caller's routines.
     *
     * @param caller the signed-in user
     * @param id the routine
     * @return the workout to fill in
     */
    @GetMapping("/routines/{id}/draft")
    @Operation(operationId = "getWorkoutDraft", summary = "Start a workout from a routine",
            description = "The routine's exercises and sets. Each set starts with the numbers from the last workout "
                    + "of this routine, when that set was done; otherwise with the routine's numbers.")
    @ApiResponse(responseCode = "200", description = "The workout to fill in.")
    @ApiResponse(responseCode = "404", description = "No such routine among yours.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public WorkoutDraftResponse draft(AuthenticatedUser caller, @PathVariable UUID id) {
        return WorkoutDraftResponse.from(training.draft(caller.id(), id));
    }

    // ---- Workouts ----

    /**
     * Lists the caller's workouts in a month.
     *
     * @param caller the signed-in user
     * @param month the month, as YYYY-MM
     * @return the workouts by day
     */
    @GetMapping("/workouts/calendar")
    @Operation(operationId = "getWorkoutCalendar", summary = "My workouts in a month")
    @ApiResponse(responseCode = "200", description = "The workouts by day.")
    @ApiResponse(responseCode = "400", description = "The month is not YYYY-MM between 2000 and 2100.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public CalendarResponse calendar(AuthenticatedUser caller,
            @Parameter(description = "YYYY-MM", example = "2026-12") @RequestParam @Pattern(regexp = YEAR_MONTH)
            String month) {
        return CalendarResponse.from(training.month(caller.id(), YearMonth.parse(month)));
    }

    /**
     * Lists the caller's workouts on one day.
     *
     * @param caller the signed-in user
     * @param date the day
     * @return the workouts in full
     */
    @GetMapping("/workouts")
    @Operation(operationId = "getWorkoutDay", summary = "My workouts on one day",
            description = "In full, in the order they were saved.")
    @ApiResponse(responseCode = "200", description = "The day's workouts.")
    @ApiResponse(responseCode = "400", description = "The date is not YYYY-MM-DD.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public WorkoutDayResponse day(AuthenticatedUser caller,
            @Parameter(description = "YYYY-MM-DD", example = "2026-12-07") @RequestParam
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return new WorkoutDayResponse(date,
                training.workoutsOn(caller.id(), date).stream().map(WorkoutResponse::from).toList());
    }

    /**
     * Saves a finished workout.
     *
     * @param caller the signed-in user
     * @param request the workout
     * @return the saved workout
     */
    @PostMapping(value = "/workouts", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "saveWorkout", summary = "Save a finished workout to my calendar",
            description = "From one of your routines, on your calendar day. A set with 0 reps was skipped. "
                    + "At most 10 workouts a day.")
    @ApiResponse(responseCode = "201", description = "The saved workout.")
    @ApiResponse(responseCode = "400", description = "A value or the day was not accepted, an exercise is not yours, "
            + "or the day has 10 workouts already.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No such routine among yours.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public WorkoutResponse saveWorkout(AuthenticatedUser caller, @Valid @RequestBody SaveWorkout request) {
        return WorkoutResponse.from(training.saveWorkout(caller.id(), request.routineId(), request.performedOn(),
                request.planned()));
    }

    /**
     * Returns one of the caller's workouts.
     *
     * @param caller the signed-in user
     * @param id the workout
     * @return the workout
     */
    @GetMapping("/workouts/{id}")
    @Operation(operationId = "getWorkout", summary = "One of my workouts")
    @ApiResponse(responseCode = "200", description = "The workout.")
    @ApiResponse(responseCode = "404", description = "No such workout among yours.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public WorkoutResponse workout(AuthenticatedUser caller, @PathVariable UUID id) {
        return WorkoutResponse.from(training.workout(caller.id(), id));
    }

    /**
     * Changes one of the caller's workouts.
     *
     * @param caller the signed-in user
     * @param id the workout
     * @param request the new day and sets
     * @return the workout afterwards
     */
    @PutMapping(value = "/workouts/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "updateWorkout", summary = "Change one of my workouts",
            description = "Its day and sets. Give the sets of each of its exercises, in order; the exercises "
                    + "themselves stay the same.")
    @ApiResponse(responseCode = "200", description = "The workout afterwards.")
    @ApiResponse(responseCode = "400", description = "A value or the day was not accepted, or the number of "
            + "exercises does not match.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No such workout among yours.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public WorkoutResponse updateWorkout(AuthenticatedUser caller, @PathVariable UUID id,
            @Valid @RequestBody UpdateWorkout request) {
        return WorkoutResponse.from(training.updateWorkout(caller.id(), id, request.performedOn(), request.sets()));
    }

    /**
     * Deletes one of the caller's workouts.
     *
     * @param caller the signed-in user
     * @param id the workout
     */
    @DeleteMapping("/workouts/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deleteWorkout", summary = "Delete one of my workouts")
    @ApiResponse(responseCode = "204", description = "The workout was deleted.")
    @ApiResponse(responseCode = "404", description = "No such workout among yours.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public void deleteWorkout(AuthenticatedUser caller, @PathVariable UUID id) {
        training.deleteWorkout(caller.id(), id);
    }
}
