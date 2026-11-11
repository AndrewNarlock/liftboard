package com.liftboard.common.error;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.liftboard.common.web.RequestId;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * The single shape of every error response, following RFC 9457 (Problem Details for HTTP APIs).
 *
 * <p>It is sent as {@code application/problem+json}. It never contains stack traces, SQL, or class
 * names. To investigate an error, look up {@link #requestId()} in the server logs.
 *
 * @param type a stable URI for the kind of error, for example {@code urn:liftboard:problem:not-found}
 * @param title a short summary that is the same for every error of this type
 * @param status the HTTP status code, repeated in the body for convenience
 * @param detail what went wrong this time, safe to show to the user
 * @param code the machine-readable error code; clients should switch on this
 * @param requestId the id of the failed request, also sent in the {@code X-Request-Id} header
 * @param errors the rejected fields; present only for validation errors
 */
@Schema(name = "ApiError", description = "Error response in RFC 9457 problem-details form.")
public record ApiError(
        @Schema(example = "urn:liftboard:problem:validation-failed", requiredMode = Schema.RequiredMode.REQUIRED)
        String type,
        @Schema(example = "Validation failed", requiredMode = Schema.RequiredMode.REQUIRED)
        String title,
        @Schema(example = "400", requiredMode = Schema.RequiredMode.REQUIRED)
        int status,
        @Schema(example = "One or more fields are invalid.", requiredMode = Schema.RequiredMode.REQUIRED)
        String detail,
        @Schema(description = "Machine-readable error code. Switch on this, not on the text.",
                requiredMode = Schema.RequiredMode.REQUIRED)
        ErrorCode code,
        @Schema(description = "Quote this id when reporting a problem.",
                example = "0b9d4c1e-6f1b-4a43-9d9e-2f3f1c7a5b10")
        @JsonInclude(JsonInclude.Include.NON_NULL)
        String requestId,
        @Schema(description = "Rejected fields. Present only when code is VALIDATION_FAILED.")
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        List<FieldViolation> errors) {

    /** The media type of every error response. */
    public static final String MEDIA_TYPE = "application/problem+json";

    /**
     * Normalizes the list of field errors so it is never {@code null} and cannot be changed later.
     */
    public ApiError {
        errors = errors == null ? List.of() : List.copyOf(errors);
    }

    /**
     * Builds an error for the current request with the default text for the code.
     *
     * @param code the kind of error
     * @return an error tagged with the current request id
     */
    public static ApiError of(ErrorCode code) {
        return of(code, code.title(), List.of());
    }

    /**
     * Builds an error for the current request.
     *
     * @param code the kind of error
     * @param detail a message that is safe to show to the caller
     * @return an error tagged with the current request id
     */
    public static ApiError of(ErrorCode code, String detail) {
        return of(code, detail, List.of());
    }

    /**
     * Builds an error for the current request that lists rejected fields.
     *
     * @param code the kind of error
     * @param detail a message that is safe to show to the caller
     * @param errors the rejected fields
     * @return an error tagged with the current request id
     */
    public static ApiError of(ErrorCode code, String detail, List<FieldViolation> errors) {
        return new ApiError(code.typeUri(), code.title(), code.httpStatus(), detail, code,
                RequestId.current().orElse(null), errors);
    }
}
