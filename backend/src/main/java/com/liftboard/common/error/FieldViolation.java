package com.liftboard.common.error;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * One rejected field in a request.
 *
 * @param field the name of the field, using dots for nested fields (for example {@code address.city})
 * @param message why it was rejected, safe to show to the user
 */
@Schema(name = "FieldViolation", description = "One rejected field in a request.")
public record FieldViolation(
        @Schema(description = "Field name; nested fields use dots.", example = "username",
                requiredMode = Schema.RequiredMode.REQUIRED)
        String field,
        @Schema(description = "Why the field was rejected.", example = "must not be blank",
                requiredMode = Schema.RequiredMode.REQUIRED)
        String message) {
}
