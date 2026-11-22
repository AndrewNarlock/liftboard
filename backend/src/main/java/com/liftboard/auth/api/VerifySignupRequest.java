package com.liftboard.auth.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Finishes a signup with the emailed code.
 *
 * @param email the address used to sign up
 * @param code the 6-digit code from the email
 * @param deviceName a short name for this device, shown in the data export; optional
 */
@Schema(name = "VerifySignupRequest")
public record VerifySignupRequest(
        @NotBlank @Email @Size(max = 254) String email,
        @NotBlank @Size(max = 20) @Schema(example = "042917") String code,
        @Size(max = 100) String deviceName) {
}
