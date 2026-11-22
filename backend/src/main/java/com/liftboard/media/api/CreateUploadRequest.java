package com.liftboard.media.api;

import com.liftboard.media.domain.UploadPurpose;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * Asks for a pre-signed upload URL.
 *
 * @param purpose what the file is for
 * @param contentType the file's MIME type; {@code image/jpeg} or {@code image/png} for avatars
 * @param sizeBytes the file's exact size; the URL only accepts this size
 */
@Schema(name = "CreateUploadRequest")
public record CreateUploadRequest(
        @NotNull UploadPurpose purpose,
        @NotBlank @Size(max = 100) @Schema(example = "image/jpeg") String contentType,
        @NotNull @Positive @Schema(example = "348112") Long sizeBytes) {
}
