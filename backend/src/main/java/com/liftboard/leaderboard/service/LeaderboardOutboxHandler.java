package com.liftboard.leaderboard.service;

import com.liftboard.common.outbox.OutboxHandler;
import com.liftboard.common.outbox.OutboxWriter;
import com.liftboard.leaderboard.domain.BoardImproved;
import com.liftboard.leaderboard.domain.BoardQuery;
import com.liftboard.leaderboard.domain.BoardType;
import com.liftboard.leaderboard.domain.LeaderboardStore;
import com.liftboard.leaderboard.domain.SliceBest;
import com.liftboard.lifts.domain.LiftChanged;
import com.liftboard.notifications.domain.NewNotification;
import com.liftboard.notifications.service.Notifier;
import java.util.List;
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
 *
 * <p>Each improvement is also announced as a {@link BoardImproved} event with the number passed and
 * the lifter's all-time rank, for levels and achievements (docs/adr/0021).
 */
@Component
public class LeaderboardOutboxHandler implements OutboxHandler<LiftChanged> {

    /** The most lifters told about one pass. */
    static final int MAX_PASSED_NOTIFIED = 10;

    private final LeaderboardStore store;
    private final Notifier notifier;
    private final OutboxWriter outbox;

    /**
     * Creates the handler.
     *
     * @param store the leaderboard store
     * @param notifier tells passed lifters
     * @param outbox announces the improvement
     */
    public LeaderboardOutboxHandler(LeaderboardStore store, Notifier notifier, OutboxWriter outbox) {
        this.store = store;
        this.notifier = notifier;
        this.outbox = outbox;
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
        List<UUID> passedLifters = store.passedBy(payload, before, best, MAX_PASSED_NOTIFIED);
        for (UUID passed : passedLifters) {
            notifier.notify(NewNotification.passedOnBoard(payload.userId(), passed, payload.gymId(),
                    payload.liftType().name(), best.liftId()));
        }
        Long rank = store.entryOf(BoardQuery.unfiltered(payload.gymId(), BoardType.of(payload.liftType()),
                payload.verificationStatus(), null), payload.userId()).map(e -> e.rank()).orElse(null);
        outbox.append(BoardImproved.EVENT_TYPE, new BoardImproved(payload.userId(), payload.gymId(),
                payload.liftType(), payload.verificationStatus(), best.liftId(), passedLifters.size(), rank));
    }
}
