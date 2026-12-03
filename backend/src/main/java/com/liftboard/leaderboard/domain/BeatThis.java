package com.liftboard.leaderboard.domain;

import com.liftboard.lifts.domain.Strength;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * The "Beat this" card (docs/PLAN.md section 5.3): where the signed-in lifter stands on the board
 * they are looking at, with its filters, and what they need to take first place on it.
 *
 * @param leader the best lifter on the board other than the viewer, or {@code null} if there is none
 * @param you the viewer's own row on the board, or {@code null} if they have no lift on it
 * @param youLead {@code true} if the viewer is in first place
 * @param gapKg when behind: how far the viewer's weight is below the leader's (the leader's whole
 *     weight if the viewer has none); when leading: the viewer's margin over second place;
 *     {@code null} when nobody else is on the board
 * @param targets when behind on a single-lift board: sets that would take first place, since boards
 *     rank by weight, then reps (docs/adr/0020). A little more weight for a single, and the
 *     leader's weight for one more rep when that stays within {@value Strength#MAX_REPS} reps.
 *     Otherwise empty
 */
public record BeatThis(BoardEntry leader, BoardEntry you, boolean youLead, BigDecimal gapKg, List<Target> targets) {

    static final String STEP_TEXT = "0.5";
    /** A heavier target is the leader's weight plus this step, the smallest common plate jump. */
    public static final BigDecimal STEP_KG = new BigDecimal(STEP_TEXT);

    /** Copies the list. */
    public BeatThis {
        targets = List.copyOf(targets);
    }

    /**
     * Works out the card.
     *
     * @param board the board, which decides whether rep targets make sense
     * @param leader the best row that is not the viewer's, or {@code null}
     * @param you the viewer's row, or {@code null}
     * @return the card
     */
    public static BeatThis of(BoardType board, BoardEntry leader, BoardEntry you) {
        if (leader == null) {
            return new BeatThis(null, you, you != null, null, List.of());
        }
        if (you != null && you.rank() < leader.rank()) {
            return new BeatThis(leader, you, true, you.scoreKg().subtract(leader.scoreKg()), List.of());
        }
        BigDecimal gap = you == null ? leader.scoreKg() : leader.scoreKg().subtract(you.scoreKg());
        return new BeatThis(leader, you, false, gap, board.isTotal() ? List.of() : targets(leader));
    }

    private static List<Target> targets(BoardEntry leader) {
        List<Target> targets = new ArrayList<>();
        targets.add(new Target(1, leader.scoreKg().add(STEP_KG)));
        int reps = leader.reps() == null ? 1 : leader.reps();
        if (reps < Strength.MAX_REPS) {
            targets.add(new Target(reps + 1, leader.scoreKg()));
        }
        return targets;
    }

    /**
     * A set that would take first place.
     *
     * @param reps for this many reps
     * @param weightKg lift this much
     */
    public record Target(int reps, BigDecimal weightKg) {
    }
}
