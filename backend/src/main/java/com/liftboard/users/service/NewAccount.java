package com.liftboard.users.service;

import com.liftboard.users.domain.Division;
import java.time.LocalDate;

/**
 * What is needed to create an account.
 *
 * @param email the verified email address
 * @param username the requested username
 * @param birthDate the birth date; the user must be 18 or older
 * @param division the leaderboard division
 */
public record NewAccount(String email, String username, LocalDate birthDate, Division division) {

    /** Never prints personal data. */
    @Override
    public String toString() {
        return "NewAccount[username=" + username + "]";
    }
}
