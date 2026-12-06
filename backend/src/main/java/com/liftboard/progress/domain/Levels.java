package com.liftboard.progress.domain;

/**
 * The level curve (docs/PLAN.md section 18.2): going from level n to n + 1 costs
 * {@code round(100 + 25 × (n − 1)^1.3)} XP, so each level costs more than the one before. Level 1
 * starts at 0 XP and the highest level is {@value #MAX_LEVEL}.
 *
 * <p>The thresholds are worked out once with {@link StrictMath}, so they are the same on every machine.
 */
public final class Levels {

    /** The highest level. */
    public static final int MAX_LEVEL = 999;

    /** {@code START[level]} is the total XP at which {@code level} begins; index 0 is unused. */
    private static final long[] START = build();

    private Levels() {
    }

    private static long[] build() {
        long[] start = new long[MAX_LEVEL + 1];
        start[1] = 0;
        for (int level = 1; level < MAX_LEVEL; level++) {
            start[level + 1] = start[level] + cost(level);
        }
        return start;
    }

    /**
     * Returns the XP needed to go from a level to the next one.
     *
     * @param level 1 to {@value #MAX_LEVEL} − 1
     * @return the XP
     * @throws IllegalArgumentException if the level is out of range
     */
    public static long cost(int level) {
        if (level < 1 || level >= MAX_LEVEL) {
            throw new IllegalArgumentException("level must be between 1 and " + (MAX_LEVEL - 1));
        }
        return Math.round(100 + 25 * StrictMath.pow(level - 1, 1.3));
    }

    /**
     * Returns the total XP at which a level begins.
     *
     * @param level 1 to {@value #MAX_LEVEL}
     * @return the XP; 0 for level 1
     * @throws IllegalArgumentException if the level is out of range
     */
    public static long startOf(int level) {
        if (level < 1 || level > MAX_LEVEL) {
            throw new IllegalArgumentException("level must be between 1 and " + MAX_LEVEL);
        }
        return START[level];
    }

    /**
     * Returns the level a total XP reaches.
     *
     * @param totalXp the lifter's total; a negative total counts as 0
     * @return 1 to {@value #MAX_LEVEL}
     */
    public static int levelFor(long totalXp) {
        int low = 1;
        int high = MAX_LEVEL;
        while (low < high) {
            int mid = (low + high + 1) >>> 1;
            if (START[mid] <= totalXp) {
                low = mid;
            } else {
                high = mid - 1;
            }
        }
        return low;
    }
}
