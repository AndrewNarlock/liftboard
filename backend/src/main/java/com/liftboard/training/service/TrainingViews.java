package com.liftboard.training.service;

import com.liftboard.training.domain.CalendarEntry;
import com.liftboard.training.domain.Exercise;
import com.liftboard.training.domain.RoutineSummary;
import java.time.YearMonth;
import java.util.List;

/** What the training service returns besides the domain records. */
public final class TrainingViews {

    private TrainingViews() {
    }

    /**
     * The exercises a user can pick, and how many more of their own they can add.
     *
     * @param exercises built-in and own exercises, by name
     * @param ownCount how many the user added
     * @param ownLimit how many they can add in all
     */
    public record ExerciseList(List<Exercise> exercises, int ownCount, int ownLimit) {
    }

    /**
     * A user's routines and their routine limit.
     *
     * @param routines the routines, oldest first
     * @param limit how many routines they can have
     * @param premium whether they have Premium
     */
    public record RoutineList(List<RoutineSummary> routines, int limit, boolean premium) {
    }

    /**
     * The workouts in one month.
     *
     * @param month the month
     * @param workouts the workouts by day
     */
    public record MonthOfWorkouts(YearMonth month, List<CalendarEntry> workouts) {
    }
}
