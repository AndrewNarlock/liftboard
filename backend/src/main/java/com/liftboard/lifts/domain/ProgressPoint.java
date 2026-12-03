package com.liftboard.lifts.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One point of a progress chart: the heaviest weight lifted of a lift on one day (UTC).
 *
 * @param liftType the lift
 * @param day the day
 * @param bestWeightKg the day's heaviest weight
 */
public record ProgressPoint(LiftType liftType, LocalDate day, BigDecimal bestWeightKg) {
}
