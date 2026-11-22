package com.liftboard.users.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/**
 * Sets the avatar from a finished upload.
 *
 * @param uploadId the id from {@code POST /api/v1/media/uploads} with purpose {@code AVATAR}
 */
@Schema(name = "SetAvatarRequest")
public record SetAvatarRequest(@NotNull UUID uploadId) {
}
