package com.liftboard.system.domain;

import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class SystemStatusTest {

    @Test
    void rejectsMissingValues() {
        assertThatNullPointerException().isThrownBy(() -> new SystemStatus(null, Instant.EPOCH));
        assertThatNullPointerException().isThrownBy(() -> new SystemStatus("1.0.0", null));
    }
}
