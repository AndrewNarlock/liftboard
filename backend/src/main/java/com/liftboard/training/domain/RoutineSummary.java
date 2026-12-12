package com.liftboard.training.domain;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * A routine as the routines list shows it.
 *
 * @param id the routine
 * @param name its name
 * @param exerciseNames the names of its exercises, in order
 * @param setCount how many sets it plans in all
 * @param lastDoneOn the day of the latest workout saved from it, or {@code null} if never
 */
public record RoutineSummary(UUID id, String name, List<String> exerciseNames, int setCount, LocalDate lastDoneOn) {

    /**
     * Creates the summary with an unmodifiable copy of the names.
     *
     * @param id the routine
     * @param name its name
     * @param exerciseNames its exercises' names
     * @param setCount its set count
     * @param lastDoneOn its last workout day, or {@code null}
     */
    public RoutineSummary {
        exerciseNames = List.copyOf(exerciseNames);
    }
}
