package com.liftboard.leaderboard.domain;

import com.liftboard.lifts.domain.LiftChanged;
import com.liftboard.lifts.domain.VerificationStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where rankings come from (docs/PLAN.md sections 6.2 and 12, docs/adr/0010). The SQL version,
 * which ranks straight from the {@code lifts} table, is the default; a Redis version of the same
 * interface can replace it when load tests show the need.
 *
 * <p>Every method leaves out lifters who deleted their account or turned off "appear on gym
 * leaderboards". Boards rank by the weight lifted; equal weights go to more reps, then to whoever
 * lifted it first, then to the lower user id, so the order is total (docs/adr/0020).
 */
public interface LeaderboardStore {

    /**
     * Reads one page of a board, and the viewer's own row, ranking the board only once.
     *
     * @param query the board; its {@code viewerId} decides whose row comes back as well
     * @param after where the previous page ended, or {@code null} for the first page
     * @param limit the most rows to return
     * @return the rows, where the next page starts, and the viewer's row
     */
    BoardPage page(BoardQuery query, BoardCursor after, int limit);

    /**
     * Finds one lifter's row on a board.
     *
     * @param query the board
     * @param userId the lifter
     * @return the row with its rank, or empty if the lifter has no matching lift or is hidden
     */
    Optional<BoardEntry> entryOf(BoardQuery query, UUID userId);

    /**
     * Finds one lifter's row on a board as if one of their lifts did not count: where they stood
     * before it, for a record post's old rank.
     *
     * @param query the board
     * @param userId the lifter
     * @param liftId the lift to leave out; it must be the lifter's
     * @return the row with its rank, or empty if the lifter has no other matching lift or is hidden
     */
    Optional<BoardEntry> entryWithout(BoardQuery query, UUID userId, UUID liftId);

    /**
     * Returns the best row that is not this lifter's: the number they have to beat.
     *
     * @param query the board
     * @param userId the lifter to skip
     * @return the leader among everyone else, or empty if nobody else is on the board
     */
    Optional<BoardEntry> leaderExcluding(BoardQuery query, UUID userId);

    /**
     * Returns first place on a gym's all-time board, for each lift that has one.
     *
     * @param gymId the gym
     * @param tier the board
     * @return at most one holder per lift
     */
    List<RecordHolder> recordHolders(UUID gymId, VerificationStatus tier);

    /**
     * Returns every gym record a lifter holds (first place on an all-time board).
     *
     * @param userId the lifter
     * @return the records, newest first; empty if the lifter is hidden from boards
     */
    List<HeldRecord> recordsHeldBy(UUID userId);

    /**
     * Brings derived data up to date after a lifter's lifts changed. Idempotent: running it again,
     * or for changes in a different order, gives the same result.
     *
     * @param change the slice that changed
     */
    void refresh(LiftChanged change);

    /**
     * Reads a lifter's best for one gym, lift and tier: their row on the all-time board, whether or
     * not they are shown on boards.
     *
     * @param slice the gym, lift, tier and lifter
     * @return the best, or empty if they have no lift there
     */
    Optional<SliceBest> bestOf(LiftChanged slice);

    /**
     * Lists the lifters a lifter just passed on a gym's all-time board: visible lifters who ranked
     * above their old best (or anyone, if they had none) and now rank below their new best, nearest
     * the top first. Nobody is listed if the lifter is hidden from boards, and nobody in a block with
     * the lifter is listed.
     *
     * @param slice the gym, lift, tier and lifter
     * @param before the lifter's best before, or {@code null}
     * @param after the lifter's best now
     * @param limit the most lifters
     * @return their ids
     */
    List<UUID> passedBy(LiftChanged slice, SliceBest before, SliceBest after, int limit);
}
