package com.liftboard.lifts.service;

import com.liftboard.common.error.ApiException;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.common.outbox.OutboxWriter;
import com.liftboard.common.pagination.KeysetCursor;
import com.liftboard.lifts.domain.Lift;
import com.liftboard.lifts.domain.LiftChanged;
import com.liftboard.lifts.domain.LiftRemoved;
import com.liftboard.lifts.domain.ModeratedLift;
import com.liftboard.lifts.repository.LiftQueries;

import com.liftboard.lifts.repository.LiftRepository;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What the moderation feature needs from lifts (docs/PLAN.md sections 5.6 and 13.10, docs/adr/0015):
 * who may report a lift, the flagged-lift queue, and removing a fake lift or keeping a flagged one.
 * Nothing here checks roles or writes the audit log; the moderation feature does both.
 *
 * <p>A removed lift is deleted, as section 13.10 asks for a fake lift: it leaves every board at once
 * (its record post goes with it), and the {@code lift.changed} event recomputes the lifter's best.
 */
@Service
public class LiftModeration {

    private final LiftRepository lifts;
    private final LiftQueries queries;
    private final OutboxWriter outbox;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param lifts lift records
     * @param queries moderation reads
     * @param outbox recomputes boards after a removal
     * @param clock the application clock
     */
    public LiftModeration(LiftRepository lifts, LiftQueries queries, OutboxWriter outbox, Clock clock) {
        this.lifts = lifts;
        this.queries = queries;
        this.outbox = outbox;
        this.clock = clock;
    }

    /**
     * Returns the owner of a lift the viewer may report.
     *
     * @param viewerId the viewer
     * @param liftId the lift
     * @return the owner, or empty if the viewer cannot see it, or it is their own
     */
    @Transactional(readOnly = true)
    public Optional<UUID> reportableOwner(UUID viewerId, UUID liftId) {
        return queries.reportableOwner(viewerId, liftId);
    }

    /**
     * Reads a lift for the admin page.
     *
     * @param liftId the lift
     * @return the lift, or empty if it was deleted
     */
    @Transactional(readOnly = true)
    public Optional<ModeratedLift> find(UUID liftId) {
        return queries.forModeration(liftId);
    }

    /**
     * Lists flagged lifts no moderator has checked, newest first.
     *
     * @param after where the previous page ended, or {@code null}
     * @param limit the most rows
     * @return the lifts
     */
    @Transactional(readOnly = true)
    public List<ModeratedLift> flagged(KeysetCursor after, int limit) {
        return queries.flagged(after, limit);
    }

    /**
     * Counts flagged lifts no moderator has checked.
     *
     * @return the count
     */
    @Transactional(readOnly = true)
    public long flaggedCount() {
        return queries.countFlagged();
    }

    /**
     * Removes a lift from every board by deleting it. The XP and achievements it earned are taken
     * back (docs/adr/0021).
     *
     * @param liftId the lift
     * @return the removed lift, for the audit log and the lifter's notice
     * @throws ApiException {@code NOT_FOUND} if there is no such lift
     */
    @Transactional
    public ModeratedLift remove(UUID liftId) {
        ModeratedLift row = queries.forModeration(liftId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Lift not found."));
        Lift lift = lifts.findById(liftId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Lift not found."));
        lifts.delete(lift);
        lifts.flush();
        outbox.append(LiftChanged.EVENT_TYPE, lift.changed());
        outbox.append(LiftRemoved.EVENT_TYPE, new LiftRemoved(lift.userId(), lift.id()));
        return row;
    }

    /**
     * Records that a moderator checked a flagged lift and kept it, so it leaves the queue.
     *
     * @param liftId the lift
     * @throws ApiException {@code NOT_FOUND} if there is no such lift
     */
    @Transactional
    public void keep(UUID liftId) {
        if (!queries.markReviewed(liftId, clock.instant())) {
            throw new ApiException(ErrorCode.NOT_FOUND, "Lift not found.");
        }
    }
}
