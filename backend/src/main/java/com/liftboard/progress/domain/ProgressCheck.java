package com.liftboard.progress.domain;

import com.liftboard.progress.domain.Achievement.Scope;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Outbox payload: something that can change a lifter's progress happened, so re-check it
 * (docs/adr/0021). Progress writes it from the handlers of events other features also handle, so a
 * fault in progress only retries this event and never holds up leaderboards or counts.
 *
 * @param userId the lifter
 * @param scopes which facts to re-check
 */
public record ProgressCheck(UUID userId, List<Scope> scopes) {

    /** The outbox event type. */
    public static final String EVENT_TYPE = "progress.check";

    /** Checks the values. */
    public ProgressCheck {
        Objects.requireNonNull(userId, "userId");
        scopes = List.copyOf(Objects.requireNonNull(scopes, "scopes"));
    }
}
