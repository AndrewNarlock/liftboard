package com.liftboard.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class ErrorCodeTest {

    @ParameterizedTest
    @EnumSource(ErrorCode.class)
    void everyCodeIsAnErrorStatusWithATitleAndAStableType(ErrorCode code) {
        assertThat(code.httpStatus()).isBetween(400, 599);
        assertThat(code.title()).isNotBlank();
        assertThat(code.typeUri()).matches("urn:liftboard:problem:[a-z]+(-[a-z]+)*");
    }

    @Test
    void typeUriIsTheKebabCaseName() {
        assertThat(ErrorCode.VALIDATION_FAILED.typeUri()).isEqualTo("urn:liftboard:problem:validation-failed");
        assertThat(ErrorCode.NOT_FOUND.typeUri()).isEqualTo("urn:liftboard:problem:not-found");
    }

    @ParameterizedTest
    @CsvSource({
        "400, MALFORMED_REQUEST",
        "401, UNAUTHENTICATED",
        "403, FORBIDDEN",
        "404, NOT_FOUND",
        "405, METHOD_NOT_ALLOWED",
        "406, NOT_ACCEPTABLE",
        "409, CONFLICT",
        "413, PAYLOAD_TOO_LARGE",
        "415, UNSUPPORTED_MEDIA_TYPE",
        "429, RATE_LIMITED",
        "500, INTERNAL_ERROR",
        "503, SERVICE_UNAVAILABLE",
    })
    void knownStatusesMapToTheirCode(int status, ErrorCode expected) {
        assertThat(ErrorCode.fromHttpStatus(status)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
        "418, MALFORMED_REQUEST",
        "422, MALFORMED_REQUEST",
        "499, MALFORMED_REQUEST",
        "502, INTERNAL_ERROR",
        "504, INTERNAL_ERROR",
        "200, INTERNAL_ERROR",
        "0, INTERNAL_ERROR",
    })
    void unknownStatusesFallBackByClass(int status, ErrorCode expected) {
        assertThat(ErrorCode.fromHttpStatus(status)).isEqualTo(expected);
    }

    @Test
    void aGeneric400IsNeverReportedAsAValidationFailure() {
        // VALIDATION_FAILED promises a list of fields, which a bare 400 from the framework cannot give.
        assertThat(ErrorCode.fromHttpStatus(400)).isNotEqualTo(ErrorCode.VALIDATION_FAILED);
    }
}
