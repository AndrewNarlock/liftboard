package com.liftboard.training.domain;

import java.util.List;
import java.util.UUID;

/**
 * A workout ready to be filled in: a routine's exercises and sets, with the numbers from the last
 * time it was done where there are any (see {@link TrainingRules#draft}).
 *
 * @param routineId the routine
 * @param name the routine's name
 * @param exercises the exercises with their starting numbers
 */
public record WorkoutDraft(UUID routineId, String name, List<NamedExercise> exercises) {

    /**
     * Creates the draft with an unmodifiable copy of the exercises.
     *
     * @param routineId the routine
     * @param name its name
     * @param exercises its exercises
     */
    public WorkoutDraft {
        exercises = List.copyOf(exercises);
    }
}
