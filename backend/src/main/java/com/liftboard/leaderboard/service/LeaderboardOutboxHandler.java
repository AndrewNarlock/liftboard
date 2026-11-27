package com.liftboard.leaderboard.service;

import com.liftboard.common.outbox.OutboxHandler;
import com.liftboard.leaderboard.domain.LeaderboardStore;
import com.liftboard.lifts.domain.LiftChanged;
import org.springframework.stereotype.Component;

/**
 * Keeps leaderboard data in step with lifts: for every {@link LiftChanged} event it recomputes that
 * lifter's best for the gym, lift and tier (docs/PLAN.md section 6.6). Idempotent, so a repeated or
 * late event is harmless. When a Redis store is added, its update goes through here too.
 */
@Component
public class LeaderboardOutboxHandler implements OutboxHandler<LiftChanged> {

    private final LeaderboardStore store;

    /**
     * Creates the handler.
     *
     * @param store the leaderboard store
     */
    public LeaderboardOutboxHandler(LeaderboardStore store) {
        this.store = store;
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
        store.refresh(payload);
    }
}
