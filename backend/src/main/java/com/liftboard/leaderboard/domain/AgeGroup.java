package com.liftboard.leaderboard.domain;

/**
 * Leaderboard age groups: 18-24, then 5-year steps, then 60+ (docs/PLAN.md section 5.3). Others
 * see a lifter's group, never their age or birth date.
 */
public enum AgeGroup {
    /** 18 to 24. */
    AGE_18_24(18, 24, "18-24"),
    /** 25 to 29. */
    AGE_25_29(25, 29, "25-29"),
    /** 30 to 34. */
    AGE_30_34(30, 34, "30-34"),
    /** 35 to 39. */
    AGE_35_39(35, 39, "35-39"),
    /** 40 to 44. */
    AGE_40_44(40, 44, "40-44"),
    /** 45 to 49. */
    AGE_45_49(45, 49, "45-49"),
    /** 50 to 54. */
    AGE_50_54(50, 54, "50-54"),
    /** 55 to 59. */
    AGE_55_59(55, 59, "55-59"),
    /** 60 and over. */
    AGE_60_PLUS(60, 120, "60+");

    private final int minAge;
    private final int maxAge;
    private final String label;

    AgeGroup(int minAge, int maxAge, String label) {
        this.minAge = minAge;
        this.maxAge = maxAge;
        this.label = label;
    }

    /** @return the youngest age in the group */
    public int minAge() {
        return minAge;
    }

    /** @return the oldest age in the group (120 for 60+, the oldest age an account can have) */
    public int maxAge() {
        return maxAge;
    }

    /** @return how the group is shown, for example {@code 25-29} */
    public String label() {
        return label;
    }
}
