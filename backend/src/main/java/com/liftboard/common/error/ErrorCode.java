package com.liftboard.common.error;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * Every error the API can return, with the HTTP status that goes with it.
 *
 * <p>Clients switch on {@link #name()} (the {@code code} field of an error response), never on the
 * human-readable text. Removing or renaming a constant is a breaking API change.
 */
public enum ErrorCode {
    /** The request was understood but one or more fields failed validation. */
    VALIDATION_FAILED(400, "Validation failed"),
    /** The request could not be read: bad JSON, an unknown field, or a parameter of the wrong type. */
    MALFORMED_REQUEST(400, "Malformed request"),
    /** The emailed code is wrong, expired, already used, or has had too many wrong attempts. */
    INVALID_CODE(400, "Invalid code"),
    /** No valid credentials were supplied. */
    UNAUTHENTICATED(401, "Authentication required"),
    /** The email and password do not match an account. Never says which of the two was wrong. */
    INVALID_CREDENTIALS(401, "Invalid credentials"),
    /** The caller is known but is not allowed to do this. */
    FORBIDDEN(403, "Forbidden"),
    /**
     * The email and password (or social sign-in) are right, but a moderator has banned the account.
     * Only someone who already proved they own the account ever sees this.
     */
    ACCOUNT_SUSPENDED(403, "Account suspended"),
    /** The resource does not exist, or the caller is not allowed to know that it does. */
    NOT_FOUND(404, "Not found"),
    /** The path exists but does not support this HTTP method. */
    METHOD_NOT_ALLOWED(405, "Method not allowed"),
    /** The server cannot produce a response in any format the client accepts. */
    NOT_ACCEPTABLE(406, "Not acceptable"),
    /** The request conflicts with the current state, for example a duplicate. */
    CONFLICT(409, "Conflict"),
    /** The request body is larger than the server accepts. */
    PAYLOAD_TOO_LARGE(413, "Payload too large"),
    /** The request body is in a format the endpoint does not accept. */
    UNSUPPORTED_MEDIA_TYPE(415, "Unsupported media type"),
    /** The caller has sent too many requests and should retry later. */
    RATE_LIMITED(429, "Too many requests"),
    /** Something failed on the server. Details are in the server logs, never in the response. */
    INTERNAL_ERROR(500, "Internal server error"),
    /** The service, or something it depends on, is temporarily unavailable. */
    SERVICE_UNAVAILABLE(503, "Service unavailable");

    private static final String TYPE_PREFIX = "urn:liftboard:problem:";

    /**
     * Codes that promise something a bare HTTP status from the framework cannot give (a list of
     * fields, or a statement about credentials or codes), so they are never picked by status alone.
     */
    private static final Set<ErrorCode> ONLY_RAISED_BY_OUR_CODE =
            EnumSet.of(VALIDATION_FAILED, INVALID_CODE, INVALID_CREDENTIALS, ACCOUNT_SUSPENDED);

    private final int httpStatus;
    private final String title;

    ErrorCode(int httpStatus, String title) {
        this.httpStatus = httpStatus;
        this.title = title;
    }

    /**
     * Returns the HTTP status code sent with this error.
     *
     * @return a status code between 400 and 599
     */
    public int httpStatus() {
        return httpStatus;
    }

    /**
     * Returns the short, fixed summary of this kind of error.
     *
     * @return a title that is the same for every occurrence of this code
     */
    public String title() {
        return title;
    }

    /**
     * Returns the stable URI that identifies this kind of error, as RFC 9457 asks for.
     *
     * @return for example {@code urn:liftboard:problem:validation-failed}
     */
    public String typeUri() {
        return TYPE_PREFIX + name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    /**
     * Picks the code that best matches an HTTP status produced outside our own code, for example by
     * Spring MVC or the servlet container.
     *
     * @param status any HTTP status code
     * @return the matching code; unknown 4xx statuses map to {@link #MALFORMED_REQUEST} and
     *     everything else to {@link #INTERNAL_ERROR}
     */
    public static ErrorCode fromHttpStatus(int status) {
        for (ErrorCode code : values()) {
            if (code.httpStatus == status && !ONLY_RAISED_BY_OUR_CODE.contains(code)) {
                return code;
            }
        }
        return status >= 400 && status < 500 ? MALFORMED_REQUEST : INTERNAL_ERROR;
    }
}
