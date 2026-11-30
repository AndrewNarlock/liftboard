package com.liftboard.users.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * One person in a list (followers, following, friends, requests, blocked, search results). Holds
 * nothing private.
 *
 * @param id the user
 * @param username the username
 * @param displayName the display name, or {@code null}
 * @param avatarKey the avatar's storage key, or {@code null}
 * @param since when the follow, request or block was made; the list's order and cursor. For search
 *     results, when the account was created
 */
public record Person(UUID id, String username, String displayName, String avatarKey, Instant since) {

    /** Checks the required values. */
    public Person {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(username, "username");
        Objects.requireNonNull(since, "since");
    }
}
