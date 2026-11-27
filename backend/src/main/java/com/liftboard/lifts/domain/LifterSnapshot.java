package com.liftboard.lifts.domain;

import com.liftboard.users.domain.Division;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * The lifter as they were when a lift was performed. Private: it places the lift in a bracket and
 * is never shown to anyone else.
 *
 * @param bodyweightKg body weight, 25 to 350 kg, 2 decimals
 * @param age age in whole years, 18 to 120
 * @param division the division
 */
public record LifterSnapshot(BigDecimal bodyweightKg, int age, Division division) {

    /** Checks the ranges, which match the database constraints. */
    public LifterSnapshot {
        Objects.requireNonNull(bodyweightKg, "bodyweightKg");
        Objects.requireNonNull(division, "division");
        bodyweightKg = bodyweightKg.setScale(2, RoundingMode.HALF_UP);
        if (bodyweightKg.compareTo(BigDecimal.valueOf(25)) < 0 || bodyweightKg.compareTo(BigDecimal.valueOf(350)) > 0) {
            throw new IllegalArgumentException("bodyweightKg out of range");
        }
        if (age < 18 || age > 120) {
            throw new IllegalArgumentException("age out of range");
        }
    }

    /** Never prints the private values. */
    @Override
    public String toString() {
        return "LifterSnapshot[division=" + division + "]";
    }
}
