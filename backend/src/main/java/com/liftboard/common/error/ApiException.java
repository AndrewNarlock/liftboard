package com.liftboard.common.error;

import java.util.List;
import java.util.Objects;

/**
 * The one exception type that services throw to produce an error response.
 *
 * <p>It carries an {@link ErrorCode} instead of an HTTP type, so service code stays free of web
 * classes. The detail message is sent to the client, so it must never contain internal
 * information such as SQL, stack traces, or another user's data.
 */
public class ApiException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final ErrorCode code;
    private final transient List<FieldViolation> violations;

    /**
     * Creates an exception with the default text for the code.
     *
     * @param code the kind of error
     */
    public ApiException(ErrorCode code) {
        this(code, code.title(), List.of(), null);
    }

    /**
     * Creates an exception with a client-safe explanation.
     *
     * @param code the kind of error
     * @param detail a message that is safe to show to the caller
     */
    public ApiException(ErrorCode code, String detail) {
        this(code, detail, List.of(), null);
    }

    /**
     * Creates an exception that wraps a lower-level failure. The cause is logged, never returned.
     *
     * @param code the kind of error
     * @param detail a message that is safe to show to the caller
     * @param cause the underlying failure, kept for the server log
     */
    public ApiException(ErrorCode code, String detail, Throwable cause) {
        this(code, detail, List.of(), cause);
    }

    /**
     * Creates an exception that reports problems with specific fields.
     *
     * @param code the kind of error
     * @param detail a message that is safe to show to the caller
     * @param violations the fields that were rejected and why
     * @param cause the underlying failure, or {@code null}
     */
    public ApiException(ErrorCode code, String detail, List<FieldViolation> violations, Throwable cause) {
        super(Objects.requireNonNull(detail, "detail"), cause);
        this.code = Objects.requireNonNull(code, "code");
        this.violations = List.copyOf(violations);
    }

    /**
     * Returns the kind of error.
     *
     * @return the error code
     */
    public ErrorCode code() {
        return code;
    }

    /**
     * Returns the rejected fields, if any.
     *
     * @return an unmodifiable list, empty when the error is not about specific fields
     */
    public List<FieldViolation> violations() {
        return violations == null ? List.of() : violations;
    }
}
