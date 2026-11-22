package com.liftboard.users.service;

import java.util.UUID;

/**
 * The few account facts other features need (sign-in, emails), without exposing the entity.
 *
 * @param id the user id
 * @param email the verified email address
 * @param username the username
 */
public record UserAccount(UUID id, String email, String username) {

    /** Never prints the email address. */
    @Override
    public String toString() {
        return "UserAccount[id=" + id + "]";
    }
}
