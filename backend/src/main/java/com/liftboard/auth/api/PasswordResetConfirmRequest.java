package com.liftboard.auth.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Sets a new password with the emailed reset code.
 *
 * @param email the account's email address
 * @param code the 6-digit code from the email
 * @param newPassword 10 to 128 characters, not a common password
 */
@Schema(name = "PasswordResetConfirmRequest")
public record PasswordResetConfirmRequest(
        @NotBlank @Email @Size(max = 254) String email,
        @NotBlank @Size(max = 20) String code,
        @NotNull @Size(max = 512) String newPassword) {

    /** Never prints the password or code. */
    @Override
    public String toString() {
        return "PasswordResetConfirmRequest[]";
    }
}
