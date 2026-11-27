package com.liftboard.leaderboard.domain;

import com.liftboard.users.domain.Division;
import java.math.BigDecimal;
import java.util.Objects;

/**
 * One weight class of a division, for example men's 83 kg: more than 74 kg, up to and including
 * 83 kg. The heaviest class has no upper limit ("120+").
 *
 * @param division the division the class belongs to
 * @param code how the class is named in the API, for example {@code 83} or {@code 120+}
 * @param aboveKg the body weight must be more than this; {@code null} for the lightest class
 * @param upToKg the body weight must be at most this; {@code null} for the heaviest class
 */
public record WeightClass(Division division, String code, BigDecimal aboveKg, BigDecimal upToKg) {

    /** Checks the values. */
    public WeightClass {
        Objects.requireNonNull(division, "division");
        Objects.requireNonNull(code, "code");
        if (aboveKg != null && upToKg != null && aboveKg.compareTo(upToKg) >= 0) {
            throw new IllegalArgumentException("aboveKg must be less than upToKg");
        }
    }

    /**
     * Returns whether a body weight falls in this class.
     *
     * @param bodyweightKg the body weight
     * @return {@code true} if it is above the lower limit and at most the upper limit
     */
    public boolean contains(BigDecimal bodyweightKg) {
        return (aboveKg == null || bodyweightKg.compareTo(aboveKg) > 0)
                && (upToKg == null || bodyweightKg.compareTo(upToKg) <= 0);
    }

    /** @return how the class is shown, for example {@code 83 kg} or {@code 120+ kg} */
    public String label() {
        return code + " kg";
    }
}
