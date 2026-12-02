package com.liftboard.leaderboard.service;

import com.liftboard.common.outbox.OutboxHandler;
import com.liftboard.leaderboard.domain.LeaderboardStore;
import com.liftboard.leaderboard.domain.SliceBest;
import com.liftboard.lifts.domain.LiftChanged;
import com.liftboard.notifications.domain.NewNotification;
import com.liftboard.notifications.service.Notifier;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Keeps leaderboard data in step with lifts: for every {@link LiftChanged} event it recomputes that
 * lifter's best for the gym, lift and tier (docs/PLAN.md section 6.6). Idempotent, so a repeated or
 * late event is harmless. When a Redis store is added, its update goes through here too.
 *
 * <p>When the lifter's best improves, the lifters they passed on the gym's all-time board are
 * notified (docs/PLAN.md section 5.3, docs/adr/0017), at most {@link #MAX_PASSED_NOTIFIED} of them,
 * nearest the top first. Passes are found by comparing the best before and after the refresh, so a
 * repeated event finds no change and notifies nobody twice.
 */
@Component
public class LeaderboardOutboxHandler implements OutboxHandler<LiftChanged> {

    /** The most lifters told about one pass. */
    static final int MAX_PASSED_NOTIFIED = 10;

    private final LeaderboardStore store;
    private final Notifier notifier;

    /**
     * Creates the handler.
     *
     * @param store the leaderboard store
     * @param notifier tells passed lifters
     */
    public LeaderboardOutboxHandler(LeaderboardStore store, Notifier notifier) {
        this.store = store;
        this.notifier = notifier;
    }

    @Override
    public String eventType() {
        return LiftChanged.EVENT_TYPE;
    }

    @Override
    public Class<LiftChanged> payloadType() {
        return LiftChanged.class;
    }

    @Override
    public void handle(LiftChanged payload) {
        SliceBest before = store.bestOf(payload).orElse(null);
        store.refresh(payload);
        Optional<SliceBest> after = store.bestOf(payload);
        if (after.isEmpty() || !after.get().improvesOn(before)) {
            return;
        }
        SliceBest best = after.get();
        for (UUID passed : store.passedBy(payload, before, best, MAX_PASSED_NOTIFIED)) {
            notifier.notify(NewNotification.passedOnBoard(payload.userId(), passed, payload.gymId(),
                    payload.liftType().name(), best.liftId()));
        }
    }
}
