package com.liftboard.feed.domain;

import java.util.Objects;
import java.util.UUID;

/**
 * A lifter suggested to follow because they lift at the viewer's gyms (docs/PLAN.md section 14.5).
 *
 * @param userId the lifter
 * @param username their username
 * @param displayName their display name, or {@code null}
 * @param avatarKey their avatar key, or {@code null}
 * @param liftsAtYourGyms how many lifts they logged at gyms where the viewer has lifted
 */
public record Suggestion(UUID userId, String username, String displayName, String avatarKey, long liftsAtYourGyms) {

    /** Checks the required values. */
    public Suggestion {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(username, "username");
    }
}
