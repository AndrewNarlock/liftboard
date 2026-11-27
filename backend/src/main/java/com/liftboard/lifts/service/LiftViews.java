package com.liftboard.lifts.service;

import com.liftboard.lifts.domain.LiftBest;
import com.liftboard.lifts.domain.LiftSummary;
import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.domain.ProgressPoint;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** What the lift services take and return. Plain values, so no entity reaches the API layer. */
public final class LiftViews {

    private LiftViews() {
    }

    /**
     * A lift to log. Who logs it comes from the access token, never from here.
     *
     * @param gymId where
     * @param liftType which lift
     * @param weightKg the weight in kilograms, at most 2 decimals
     * @param reps 1 to 10
     * @param note an optional note
     * @param bodyWeightKg the lifter's body weight now, recorded first if given; required when the
     *     latest recorded weight is 30 days old or more
     * @param latitude the phone's position, for the soft "far from the gym" check; never stored
     * @param longitude see {@code latitude}
     */
    public record LogLiftCommand(UUID gymId, LiftType liftType, BigDecimal weightKg, int reps, String note,
            BigDecimal bodyWeightKg, Double latitude, Double longitude) {
    }

    /**
     * A lift with the name of its gym, as lists show it.
     *
     * @param lift the lift
     * @param gymName the gym's name, or {@code null} if the gym no longer exists
     */
    public record GymLift(LiftSummary lift, String gymName) {
    }

    /**
     * A page of lift history.
     *
     * @param lifts newest first
     * @param nextCursor where the next page starts, or {@code null} on the last page
     */
    public record LiftPage(List<GymLift> lifts, String nextCursor) {

        /** Copies the list. */
        public LiftPage {
            lifts = List.copyOf(lifts);
        }
    }

    /**
     * A lifter's stats across every gym.
     *
     * @param bests the best of each lift on each board
     * @param progress the best of each lift per day over the last year, oldest first
     */
    public record LiftStats(List<LiftBest> bests, List<ProgressPoint> progress) {

        /** Copies the lists. */
        public LiftStats {
            bests = List.copyOf(bests);
            progress = List.copyOf(progress);
        }
    }
}
