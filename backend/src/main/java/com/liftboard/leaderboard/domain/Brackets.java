package com.liftboard.leaderboard.domain;

import com.liftboard.users.domain.Division;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Leaderboard brackets as pure functions (docs/PLAN.md section 6.3): age groups, and weight
 * classes held in one table here, so changing a class is a one-line edit with a test.
 *
 * <p>Men use the IPF classes (59 to 120+ kg) and women theirs (47 to 84+ kg). The open division,
 * which includes everyone, has no federation list of its own; it uses the men's classes, applied to
 * every lifter's body weight (docs/adr/0010 and 0020).
 */
public final class Brackets {

    /** Upper limits of each division's classes, lightest first; a final "+" class follows the last. */
    private static final Map<Division, int[]> LIMITS = new EnumMap<>(Map.of(
            Division.MEN, new int[] {59, 66, 74, 83, 93, 105, 120},
            Division.WOMEN, new int[] {47, 52, 57, 63, 69, 76, 84},
            Division.OPEN, new int[] {59, 66, 74, 83, 93, 105, 120}));

    private static final Map<Division, List<WeightClass>> CLASSES = buildClasses();

    private Brackets() {
    }

    /**
     * Returns the age group for an age.
     *
     * @param age whole years
     * @return the group
     * @throws IllegalArgumentException if the age is under 18 or over 120
     */
    public static AgeGroup ageGroup(int age) {
        if (age < 18) {
            throw new IllegalArgumentException("under 18");
        }
        for (AgeGroup group : AgeGroup.values()) {
            if (age <= group.maxAge()) {
                return group;
            }
        }
        throw new IllegalArgumentException("age out of range");
    }

    /**
     * Returns a division's weight classes, lightest first.
     *
     * @param division the division
     * @return the classes
     */
    public static List<WeightClass> weightClasses(Division division) {
        return CLASSES.get(Objects.requireNonNull(division, "division"));
    }

    /**
     * Returns the class a body weight falls in.
     *
     * @param division the division
     * @param bodyweightKg the body weight
     * @return the class; every weight falls in exactly one
     */
    public static WeightClass weightClass(Division division, BigDecimal bodyweightKg) {
        Objects.requireNonNull(bodyweightKg, "bodyweightKg");
        for (WeightClass c : weightClasses(division)) {
            if (c.contains(bodyweightKg)) {
                return c;
            }
        }
        throw new IllegalStateException("weight classes do not cover " + bodyweightKg);
    }

    /**
     * Finds a division's class by its code.
     *
     * @param division the division
     * @param code for example {@code 83} or {@code 120+}
     * @return the class, or empty if the division has no such class
     */
    public static Optional<WeightClass> weightClass(Division division, String code) {
        return weightClasses(division).stream().filter(c -> c.code().equals(code)).findFirst();
    }

    private static Map<Division, List<WeightClass>> buildClasses() {
        Map<Division, List<WeightClass>> classes = new EnumMap<>(Division.class);
        for (Division division : Division.values()) {
            int[] limits = LIMITS.get(division);
            List<WeightClass> list = new ArrayList<>();
            BigDecimal above = null;
            for (int limit : limits) {
                BigDecimal upTo = BigDecimal.valueOf(limit);
                list.add(new WeightClass(division, Integer.toString(limit), above, upTo));
                above = upTo;
            }
            list.add(new WeightClass(division, limits[limits.length - 1] + "+", above, null));
            classes.put(division, List.copyOf(list));
        }
        return Map.copyOf(classes);
    }
}
