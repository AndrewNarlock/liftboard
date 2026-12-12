package com.liftboard.common.account;

import java.util.UUID;

/**
 * Says whether a user has Premium. Decided on the server only, from verified store data
 * (docs/PLAN.md section 15); never from anything the app sends.
 */
public interface PremiumStatus {

    /**
     * Returns whether a user has Premium right now.
     *
     * @param userId the user
     * @return {@code true} if they have an active Premium subscription
     */
    boolean isPremium(UUID userId);
}
