package com.liftboard.common.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ApiExceptionTest {

    @Test
    void usesTheCodeTitleWhenNoDetailIsGiven() {
        ApiException ex = new ApiException(ErrorCode.NOT_FOUND);

        assertThat(ex.code()).isEqualTo(ErrorCode.NOT_FOUND);
        assertThat(ex.getMessage()).isEqualTo("Not found");
        assertThat(ex.violations()).isEmpty();
    }

    @Test
    void keepsTheCauseForTheServerLog() {
        IllegalStateException cause = new IllegalStateException("connection refused");

        ApiException ex = new ApiException(ErrorCode.SERVICE_UNAVAILABLE, "Try again later.", cause);

        assertThat(ex).hasCause(cause).hasMessage("Try again later.");
    }

    @Test
    void copiesViolationsSoLaterChangesDoNotLeakIn() {
        List<FieldViolation> violations = new ArrayList<>(List.of(new FieldViolation("username", "is taken")));

        ApiException ex = new ApiException(ErrorCode.VALIDATION_FAILED, "Invalid.", violations, null);
        violations.clear();

        assertThat(ex.violations()).containsExactly(new FieldViolation("username", "is taken"));
    }

    @Test
    void rejectsMissingCodeOrDetail() {
        assertThatNullPointerException().isThrownBy(() -> new ApiException(null, "detail"));
        assertThatNullPointerException().isThrownBy(() -> new ApiException(ErrorCode.CONFLICT, null));
    }
}
