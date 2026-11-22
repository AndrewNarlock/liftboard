package com.liftboard.auth.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Signs in with email and password.
 *
 * @param email the email address
 * @param password the password
 * @param deviceName a short name for this device; optional
 */
@Schema(name = "LoginRequest")
public record LoginRequest(
        @NotBlank @Email @Size(max = 254) String email,
        @NotNull @Size(max = 512) String password,
        @Size(max = 100) String deviceName) {

    /** Never prints the password. */
    @Override
    public String toString() {
        return "LoginRequest[]";
    }
}
