package com.liftboard.leaderboard.domain;

import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.domain.VerificationStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Who holds first place on a gym's all-time board for one lift and tier.
 *
 * @param liftType the lift
 * @param tier the board
 * @param userId the lifter
 * @param username the lifter's username
 * @param displayName the lifter's display name, or {@code null}
 * @param avatarKey the avatar's storage key, or {@code null}
 * @param e1rmKg the record lift's estimated one-rep max, shown for interest only
 * @param weightKg the record: the weight lifted
 * @param reps the reps
 * @param achievedAt when it was lifted
 */
public record RecordHolder(LiftType liftType, VerificationStatus tier, UUID userId, String username,
        String displayName, String avatarKey, BigDecimal e1rmKg, BigDecimal weightKg, int reps, Instant achievedAt) {
}
