package com.liftboard.leaderboard.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** When a lifter's best on a board counts as better (for "passed you" notifications). */
class SliceBestTest {

    private static final Instant T = Instant.parse("2026-11-30T12:00:00Z");

    private static SliceBest best(String kg, Instant at) {
        return new SliceBest(UUID.randomUUID(), new BigDecimal(kg), at);
    }

    @Test
    void aFirstBestIsAlwaysAnImprovement() {
        assertThat(best("100", T).improvesOn(null)).isTrue();
    }

    @Test
    void aHigherScoreImproves() {
        assertThat(best("100.50", T).improvesOn(best("100.00", T.minusSeconds(60)))).isTrue();
        assertThat(best("99", T).improvesOn(best("100", T.minusSeconds(60)))).isFalse();
    }

    @Test
    void theSameScoreImprovesOnlyIfEarlier() {
        assertThat(best("100", T).improvesOn(best("100.00", T))).isFalse();
        assertThat(best("100", T.minusSeconds(1)).improvesOn(best("100", T))).isTrue();
        assertThat(best("100", T.plusSeconds(1)).improvesOn(best("100", T))).isFalse();
    }

    @Test
    void everyValueIsRequired() {
        assertThatThrownBy(() -> new SliceBest(null, BigDecimal.ONE, T)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new SliceBest(UUID.randomUUID(), null, T)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new SliceBest(UUID.randomUUID(), BigDecimal.ONE, null))
                .isInstanceOf(NullPointerException.class);
    }
}
