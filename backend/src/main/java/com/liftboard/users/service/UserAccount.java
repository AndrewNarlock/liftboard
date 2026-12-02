package com.liftboard.users.service;

import java.util.UUID;

/**
 * The few account facts other features need (sign-in, emails), without exposing the entity.
 *
 * @param id the user id
 * @param email the verified email address
 * @param username the username
 * @param banned whether a moderator has banned the account; a banned account cannot sign in
 */
public record UserAccount(UUID id, String email, String username, boolean banned) {

    /** Never prints the email address. */
    @Override
    public String toString() {
        return "UserAccount[id=" + id + ", banned=" + banned + "]";
    }
}
