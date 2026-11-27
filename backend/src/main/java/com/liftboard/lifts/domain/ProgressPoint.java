package com.liftboard.lifts.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One point of a progress chart: the best estimated one-rep max of a lift on one day (UTC).
 *
 * @param liftType the lift
 * @param day the day
 * @param bestE1rmKg the day's best
 */
public record ProgressPoint(LiftType liftType, LocalDate day, BigDecimal bestE1rmKg) {
}
