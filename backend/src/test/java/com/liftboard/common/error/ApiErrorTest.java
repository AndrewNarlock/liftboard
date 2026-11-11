package com.liftboard.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import com.liftboard.common.web.RequestId;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class ApiErrorTest {

    private final JsonMapper json = JsonMapper.builder().build();

    @AfterEach
    void clearLoggingContext() {
        MDC.clear();
    }

    @Test
    void takesTypeTitleAndStatusFromTheCode() {
        ApiError error = ApiError.of(ErrorCode.CONFLICT, "Username is taken.");

        assertThat(error.type()).isEqualTo("urn:liftboard:problem:conflict");
        assertThat(error.title()).isEqualTo("Conflict");
        assertThat(error.status()).isEqualTo(409);
        assertThat(error.detail()).isEqualTo("Username is taken.");
        assertThat(error.code()).isEqualTo(ErrorCode.CONFLICT);
    }

    @Test
    void carriesTheCurrentRequestId() {
        MDC.put(RequestId.LOG_FIELD, "req-12345678");

        assertThat(ApiError.of(ErrorCode.NOT_FOUND).requestId()).isEqualTo("req-12345678");
    }

    @Test
    void leavesOutRequestIdAndErrorsWhenThereAreNone() {
        JsonNode body = json.readTree(json.writeValueAsString(ApiError.of(ErrorCode.NOT_FOUND)));

        assertThat(body.propertyNames()).containsExactlyInAnyOrder("type", "title", "status", "detail", "code");
        assertThat(body.get("code").asString()).isEqualTo("NOT_FOUND");
        assertThat(body.get("status").asInt()).isEqualTo(404);
    }

    @Test
    void listsRejectedFieldsForValidationErrors() {
        ApiError error = ApiError.of(ErrorCode.VALIDATION_FAILED, "One or more fields are invalid.",
                List.of(new FieldViolation("reps", "must be between 1 and 10")));

        JsonNode body = json.readTree(json.writeValueAsString(error));

        assertThat(body.get("errors")).hasSize(1);
        assertThat(body.get("errors").get(0).get("field").asString()).isEqualTo("reps");
        assertThat(body.get("errors").get(0).get("message").asString()).isEqualTo("must be between 1 and 10");
    }

    @Test
    void treatsMissingErrorsAsEmpty() {
        ApiError error = new ApiError("t", "title", 400, "detail", ErrorCode.MALFORMED_REQUEST, null, null);

        assertThat(error.errors()).isEmpty();
    }
}
