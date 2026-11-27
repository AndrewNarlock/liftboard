package com.liftboard.leaderboard.domain;

import com.liftboard.lifts.domain.Strength;
import java.math.BigDecimal;
import java.util.List;

/**
 * The "Beat this" card (docs/PLAN.md section 5.3): what the signed-in lifter needs to take first
 * place in their own bracket.
 *
 * @param leader the best lifter in the bracket other than the viewer, or {@code null} if there is none
 * @param you the viewer's own row in the bracket, or {@code null} if they have no lift in it
 * @param youLead {@code true} if the viewer is in first place
 * @param gapKg when behind: how far the viewer's score is below the leader's (the leader's whole
 *     score if the viewer has none); when leading: the viewer's margin over second place;
 *     {@code null} when nobody else is on the board
 * @param targets when behind on a single-lift board: the lightest weights, in
 *     {@value #STEP_TEXT} kg steps, that would beat the leader for a few rep counts; otherwise empty
 */
public record BeatThis(BoardEntry leader, BoardEntry you, boolean youLead, BigDecimal gapKg, List<Target> targets) {

    /** The rep counts a target is offered for. */
    public static final List<Integer> TARGET_REPS = List.of(1, 3, 5);
    static final String STEP_TEXT = "0.5";
    /** Targets are rounded up to this step, the smallest common plate jump. */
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
        List<Target> targets = board.isTotal() ? List.of() : TARGET_REPS.stream()
                .map(reps -> new Target(reps, Strength.weightToBeat(leader.scoreKg(), reps, STEP_KG)))
                .toList();
        return new BeatThis(leader, you, false, gap, targets);
    }

    /**
     * A weight that would take first place.
     *
     * @param reps for this many reps
     * @param weightKg lift this much
     */
    public record Target(int reps, BigDecimal weightKg) {
    }
}
