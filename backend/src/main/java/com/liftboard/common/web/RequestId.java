package com.liftboard.common.web;

import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.MDC;

/**
 * The id that ties one HTTP request to its log lines and to any error response it produces.
 *
 * <p>The id lives in the logging context (MDC) for the duration of the request, so every log line
 * written while handling the request carries it automatically.
 */
public final class RequestId {

    /** The request and response header that carries the id. */
    public static final String HEADER = "X-Request-Id";

    /** The name of the field that holds the id in the logging context (MDC) and in JSON logs. */
    public static final String LOG_FIELD = "requestId";

    /**
     * What we accept from a caller. Anything else is replaced, so a client cannot inject line
     * breaks or other content into our logs through this header.
     */
    private static final Pattern SAFE = Pattern.compile("[A-Za-z0-9._-]{8,64}");

    private RequestId() {
    }

    /**
     * Returns the id of the request being handled on this thread.
     *
     * @return the id, or empty when called outside a request
     */
    public static Optional<String> current() {
        return Optional.ofNullable(MDC.get(LOG_FIELD));
    }

    /**
     * Chooses the id for a new request: the caller's own id if it is well-formed, otherwise a new
     * random one.
     *
     * @param supplied the value of the incoming {@code X-Request-Id} header, may be {@code null}
     * @return an id that is safe to log and to echo back
     */
    public static String resolve(String supplied) {
        if (supplied != null && SAFE.matcher(supplied).matches()) {
            return supplied;
        }
        return UUID.randomUUID().toString();
    }
}
