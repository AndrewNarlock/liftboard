package com.liftboard.auth.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * A request that only needs an email address: resend a signup code, or ask for a password reset.
 *
 * @param email the email address
 */
@Schema(name = "EmailRequest")
public record EmailRequest(@NotBlank @Email @Size(max = 254) String email) {
}
