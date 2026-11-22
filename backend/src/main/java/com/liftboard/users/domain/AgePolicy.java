package com.liftboard.users.domain;

import java.time.LocalDate;
import java.time.Period;
import java.util.Optional;

/**
 * Users must be 18 or older, which keeps child-privacy law out of scope for launch
 * (docs/PLAN.md section 5.1). Birth dates more than 120 years ago are rejected as typos.
 */
public final class AgePolicy {

    /** Minimum age in years. */
    public static final int MIN_AGE = 18;

    /** Oldest accepted age in years. */
    public static final int MAX_AGE = 120;

    private AgePolicy() {
    }

    /**
     * Returns a person's age in whole years.
     *
     * @param birthDate the birth date
     * @param today today's date in UTC
     * @return completed years; someone born on 29 February turns a year older on 1 March in
     *     non-leap years
     */
    public static int ageOn(LocalDate birthDate, LocalDate today) {
        return Period.between(birthDate, today).getYears();
    }

    /**
     * Checks a birth date.
     *
     * @param birthDate the date entered, may be {@code null}
     * @param today today's date in UTC
     * @return why it is not accepted, or empty if it is
     */
    public static Optional<String> problemWith(LocalDate birthDate, LocalDate today) {
        if (birthDate == null) {
            return Optional.of("is required");
        }
        if (birthDate.isAfter(today)) {
            return Optional.of("must be in the past");
        }
        int age = ageOn(birthDate, today);
        if (age < MIN_AGE) {
            return Optional.of("you must be at least " + MIN_AGE + " to use LiftBoard");
        }
        if (age > MAX_AGE) {
            return Optional.of("is not a valid birth date");
        }
        return Optional.empty();
    }
}
