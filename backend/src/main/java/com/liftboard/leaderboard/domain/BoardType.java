package com.liftboard.leaderboard.domain;

import com.liftboard.lifts.domain.LiftType;
import java.util.List;

/**
 * The boards each gym has: one per lift, plus a total of squat, bench and deadlift
 * (docs/PLAN.md section 5.3).
 */
public enum BoardType {
    /** Squat. */
    SQUAT(List.of(LiftType.SQUAT)),
    /** Bench press. */
    BENCH(List.of(LiftType.BENCH)),
    /** Deadlift. */
    DEADLIFT(List.of(LiftType.DEADLIFT)),
    /** Overhead press. */
    OHP(List.of(LiftType.OHP)),
    /** Squat + bench + deadlift: the sum of a lifter's best of each. Only lifters with all three appear. */
    TOTAL(List.of(LiftType.SQUAT, LiftType.BENCH, LiftType.DEADLIFT));

    private final List<LiftType> lifts;

    BoardType(List<LiftType> lifts) {
        this.lifts = lifts;
    }

    /** @return the lifts that count toward this board */
    public List<LiftType> lifts() {
        return lifts;
    }

    /** @return {@code true} for the total board */
    public boolean isTotal() {
        return lifts.size() > 1;
    }

    /**
     * Returns the board of a single lift.
     *
     * @param lift the lift
     * @return its board
     */
    public static BoardType of(LiftType lift) {
        return valueOf(lift.name());
    }
}
