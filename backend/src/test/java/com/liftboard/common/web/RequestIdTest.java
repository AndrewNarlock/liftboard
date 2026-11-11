package com.liftboard.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.MDC;

class RequestIdTest {

    @AfterEach
    void clearLoggingContext() {
        MDC.clear();
    }

    @ParameterizedTest
    @ValueSource(strings = {"abcd1234", "0b9d4c1e-6f1b-4a43-9d9e-2f3f1c7a5b10", "trace_01.AB-cd"})
    void keepsAWellFormedIdFromTheCaller(String supplied) {
        assertThat(RequestId.resolve(supplied)).isEqualTo(supplied);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
        "short",
        "has space in it",
        "line\nbreak-injection",
        "<script>alert(1)</script>",
        "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", // 65 characters, one over the limit
    })
    void replacesAMissingOrUnsafeIdWithARandomOne(String supplied) {
        String resolved = RequestId.resolve(supplied);

        assertThat(resolved).isNotEqualTo(supplied);
        assertThat(UUID.fromString(resolved)).isNotNull();
    }

    @Test
    void generatesADifferentIdEachTime() {
        assertThat(RequestId.resolve(null)).isNotEqualTo(RequestId.resolve(null));
    }

    @Test
    void currentIsEmptyOutsideARequestAndReadsTheLoggingContextInsideOne() {
        assertThat(RequestId.current()).isEmpty();

        MDC.put(RequestId.LOG_FIELD, "req-12345678");

        assertThat(RequestId.current()).contains("req-12345678");
    }
}
