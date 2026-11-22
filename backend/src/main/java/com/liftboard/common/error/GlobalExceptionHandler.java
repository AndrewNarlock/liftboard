package com.liftboard.common.error;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.BindingResult;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import tools.jackson.databind.exc.UnrecognizedPropertyException;

/**
 * Turns every exception that escapes a controller into the one {@link ApiError} response format.
 *
 * <p>Rules: client mistakes (4xx) are answered with a helpful, safe message; server failures
 * (5xx) are logged in full here and answered with a generic message, so stack traces, SQL and
 * class names never reach a client.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final MediaType PROBLEM_JSON = MediaType.parseMediaType(ApiError.MEDIA_TYPE);

    /**
     * Handles errors raised on purpose by our own code.
     *
     * @param ex the exception thrown by a service or controller
     * @return the error response described by the exception
     */
    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiError> handleApiException(ApiException ex) {
        if (ex.code().httpStatus() >= 500) {
            log.error("Request failed with {}", ex.code(), ex);
        } else {
            log.debug("Request rejected with {}: {}", ex.code(), ex.getMessage());
        }
        HttpHeaders headers = HttpHeaders.EMPTY;
        if (ex instanceof RateLimitedException limited) {
            headers = new HttpHeaders();
            headers.set(HttpHeaders.RETRY_AFTER, Long.toString(limited.retryAfterSeconds()));
        }
        return respond(ApiError.of(ex.code(), ex.getMessage(), ex.violations()), headers);
    }

    /**
     * Handles a request body that failed Bean Validation.
     *
     * @param ex the validation failure
     * @return a 400 response listing each rejected field
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleInvalidBody(MethodArgumentNotValidException ex) {
        return respond(validationError(fromBindingResult(ex.getBindingResult())), HttpHeaders.EMPTY);
    }

    /**
     * Handles path variables, query parameters and headers that failed validation.
     *
     * @param ex the validation failure
     * @return a 400 response listing each rejected parameter
     */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ApiError> handleInvalidParameters(HandlerMethodValidationException ex) {
        List<FieldViolation> violations = new ArrayList<>();
        ex.getParameterValidationResults().forEach(result -> {
            String name = result.getMethodParameter().getParameterName();
            result.getResolvableErrors().forEach(error ->
                    violations.add(new FieldViolation(name == null ? "request" : name, safe(error.getDefaultMessage()))));
        });
        return respond(validationError(violations), HttpHeaders.EMPTY);
    }

    /**
     * Handles validation failures raised below the web layer, for example by a validated service.
     *
     * @param ex the validation failure
     * @return a 400 response listing each rejected value
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiError> handleConstraintViolation(ConstraintViolationException ex) {
        List<FieldViolation> violations = ex.getConstraintViolations().stream()
                .map(v -> new FieldViolation(lastNode(v), safe(v.getMessage())))
                .toList();
        return respond(validationError(violations), HttpHeaders.EMPTY);
    }

    /**
     * Handles a body that could not be parsed: invalid JSON, a wrong value type, or an unknown field.
     *
     * @param ex the parsing failure
     * @return a 400 response; unknown fields are named so the client can fix the request
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleUnreadableBody(HttpMessageNotReadableException ex) {
        String detail = "The request body is missing or is not valid JSON.";
        if (ex.getCause() instanceof UnrecognizedPropertyException unknown) {
            detail = "Unknown field '" + unknown.getPropertyName() + "'.";
        }
        log.debug("Unreadable request body: {}", ex.getMessage());
        return respond(ApiError.of(ErrorCode.MALFORMED_REQUEST, detail), HttpHeaders.EMPTY);
    }

    /**
     * Handles a path variable or query parameter of the wrong type, for example text where a number
     * is expected.
     *
     * @param ex the conversion failure
     * @return a 400 response naming the parameter
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiError> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        return respond(ApiError.of(ErrorCode.MALFORMED_REQUEST,
                "Parameter '" + ex.getName() + "' has an invalid value."), HttpHeaders.EMPTY);
    }

    /**
     * Handles an authorization failure raised inside a controller or service (method security).
     * Failures raised earlier, in the security filter chain, are handled by the security
     * configuration and produce the same response.
     *
     * @param ex the authorization failure
     * @return a 403 response
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiError> handleAccessDenied(AccessDeniedException ex) {
        return respond(ApiError.of(ErrorCode.FORBIDDEN), HttpHeaders.EMPTY);
    }

    /**
     * Handles an authentication failure raised inside a controller or service.
     *
     * @param ex the authentication failure
     * @return a 401 response that does not say why authentication failed
     */
    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiError> handleUnauthenticated(AuthenticationException ex) {
        return respond(ApiError.of(ErrorCode.UNAUTHENTICATED), HttpHeaders.EMPTY);
    }

    /**
     * Handles everything else. Spring MVC's own exceptions (unknown path, wrong method, wrong media
     * type, missing parameter) keep their HTTP status; anything unexpected becomes a generic 500.
     *
     * @param ex the exception
     * @return the matching error response
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleOther(Exception ex) {
        if (ex instanceof ErrorResponse framework) {
            int status = framework.getStatusCode().value();
            ErrorCode code = ErrorCode.fromHttpStatus(status);
            if (status >= 500) {
                log.error("Request failed with HTTP {}", status, ex);
            } else {
                log.debug("Request rejected with HTTP {}: {}", status, ex.getMessage());
            }
            // Keep headers such as Allow (405) and Accept (415) that tell the client how to recover.
            return respond(ApiError.of(code), framework.getHeaders());
        }
        log.error("Unhandled exception", ex);
        return respond(ApiError.of(ErrorCode.INTERNAL_ERROR, "Something went wrong on our side."), HttpHeaders.EMPTY);
    }

    private static ApiError validationError(List<FieldViolation> violations) {
        return ApiError.of(ErrorCode.VALIDATION_FAILED, "One or more fields are invalid.", violations);
    }

    private static List<FieldViolation> fromBindingResult(BindingResult result) {
        List<FieldViolation> violations = new ArrayList<>();
        result.getFieldErrors().forEach(e -> violations.add(new FieldViolation(e.getField(), safe(e.getDefaultMessage()))));
        result.getGlobalErrors().forEach(e -> violations.add(new FieldViolation("request", safe(e.getDefaultMessage()))));
        return violations;
    }

    private static String lastNode(ConstraintViolation<?> violation) {
        String name = "request";
        for (Path.Node node : violation.getPropertyPath()) {
            if (node.getName() != null) {
                name = node.getName();
            }
        }
        return name;
    }

    private static String safe(String message) {
        return message == null ? "is invalid" : message;
    }

    private static ResponseEntity<ApiError> respond(ApiError error, HttpHeaders headers) {
        return ResponseEntity.status(error.status())
                .headers(headers)
                .contentType(PROBLEM_JSON)
                .body(error);
    }
}
