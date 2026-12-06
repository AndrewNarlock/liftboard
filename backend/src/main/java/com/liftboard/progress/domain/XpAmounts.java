package com.liftboard.progress.domain;

import java.time.Duration;
import java.util.Objects;

/**
 * How much XP each action gives and the daily limits (docs/PLAN.md section 18.3). Read from
 * configuration, so the amounts can change without code.
 *
 * @param lift XP for logging a lift
 * @param paidLiftsPerDay how many lifts a local day earn {@code lift} XP
 * @param firstOfDay XP for the first lift of a local day
 * @param personalBest XP for a new personal best, once per lift type a local day
 * @param passed XP for passing someone on a gym board
 * @param paidPassesPerDay how many passes a local day earn {@code passed} XP
 * @param tookFirst XP for taking first place on a gym's board
 * @param tookFirstCooldown how long before taking first place on the same gym, lift and board pays again
 * @param verified XP for a lift whose video was approved
 */
public record XpAmounts(int lift, int paidLiftsPerDay, int firstOfDay, int personalBest, int passed,
        int paidPassesPerDay, int tookFirst, Duration tookFirstCooldown, int verified) {

    /** The amounts in the plan. */
    public static final XpAmounts DEFAULTS = new XpAmounts(20, 5, 25, 50, 25, 3, 100, Duration.ofDays(30), 100);

    /** Checks the values. */
    public XpAmounts {
        Objects.requireNonNull(tookFirstCooldown, "tookFirstCooldown");
    }
}
