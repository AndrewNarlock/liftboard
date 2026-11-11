package com.liftboard.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.RequestDispatcher;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

class ApiErrorControllerTest {

    private final ApiErrorController controller = new ApiErrorController();

    @ParameterizedTest
    @CsvSource({"400, MALFORMED_REQUEST", "404, NOT_FOUND", "413, PAYLOAD_TOO_LARGE", "500, INTERNAL_ERROR"})
    void rendersTheStatusRecordedByTheContainer(int status, ErrorCode expected) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(RequestDispatcher.ERROR_STATUS_CODE, status);

        ResponseEntity<ApiError> response = controller.error(request);

        assertThat(response.getStatusCode().value()).isEqualTo(expected.httpStatus());
        assertThat(response.getHeaders().getContentType()).hasToString("application/problem+json");
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().code()).isEqualTo(expected);
        assertThat(response.getBody().detail()).isEqualTo(expected.title());
    }

    @Test
    void aDirectCallWithNoRecordedErrorIsAGeneric500() {
        ResponseEntity<ApiError> response = controller.error(new MockHttpServletRequest());

        assertThat(response.getStatusCode().value()).isEqualTo(500);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().code()).isEqualTo(ErrorCode.INTERNAL_ERROR);
    }
}
