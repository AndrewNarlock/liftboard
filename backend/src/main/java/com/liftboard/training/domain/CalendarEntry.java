package com.liftboard.training.domain;

import java.time.LocalDate;
import java.util.UUID;

/**
 * A workout as the month calendar shows it.
 *
 * @param id the workout
 * @param name its name
 * @param performedOn its day
 */
public record CalendarEntry(UUID id, String name, LocalDate performedOn) {
}
