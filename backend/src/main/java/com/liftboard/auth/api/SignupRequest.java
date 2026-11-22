package com.liftboard.auth.api;

import com.liftboard.users.domain.Division;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/**
 * Starts an email and password signup. A 6-digit code is emailed; send it to
 * {@code POST /api/v1/auth/signup/verify} to create the account.
 *
 * @param email the email address
 * @param password 10 to 128 characters, not a common password
 * @param username 3 to 20 letters, digits or underscores
 * @param birthDate the birth date; you must be 18 or older
 * @param division the leaderboard division
 * @param confirmAdult must be {@code true}: the user confirms they are 18 or older
 */
@Schema(name = "SignupRequest")
public record SignupRequest(
        @NotBlank @Email @Size(max = 254) String email,
        @NotNull @Size(max = 512) String password,
        @NotBlank @Size(max = 20) String username,
        @NotNull LocalDate birthDate,
        @NotNull Division division,
        @AssertTrue(message = "you must confirm you are 18 or older") boolean confirmAdult) {

    /** Never prints the password. */
    @Override
    public String toString() {
        return "SignupRequest[username=" + username + "]";
    }
}
