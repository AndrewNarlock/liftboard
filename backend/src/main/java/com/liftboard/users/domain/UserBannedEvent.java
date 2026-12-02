package com.liftboard.users.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Published inside the banning transaction when a moderator bans an account. The auth feature
 * listens for it and revokes every session at once, so the ban takes effect on the next request
 * (docs/adr/0016).
 *
 * @param userId the banned account
 * @param bannedAt when it was banned
 */
public record UserBannedEvent(UUID userId, Instant bannedAt) {

    /** Checks that both values are present. */
    public UserBannedEvent {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(bannedAt, "bannedAt");
    }
}
