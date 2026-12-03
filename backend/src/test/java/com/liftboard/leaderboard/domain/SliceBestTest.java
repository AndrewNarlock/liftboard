package com.liftboard.leaderboard.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Whether a new best beats an old one, in the boards' order: weight, then reps, then earlier. */
class SliceBestTest {

    private static final Instant T = Instant.parse("2026-11-30T12:00:00Z");

    private static SliceBest best(String kg, int reps, Instant at) {
        return new SliceBest(UUID.randomUUID(), new BigDecimal(kg), reps, at);
    }

    @Test
    void aFirstBestIsAlwaysAnImprovement() {
        assertThat(best("100", 1, T).improvesOn(null)).isTrue();
    }

    @Test
    void aHeavierWeightImprovesWhateverTheReps() {
        assertThat(best("100.50", 1, T).improvesOn(best("100.00", 5, T.minusSeconds(60)))).isTrue();
        assertThat(best("99", 10, T).improvesOn(best("100", 1, T.minusSeconds(60)))).isFalse();
    }

    @Test
    void theSameWeightImprovesWithMoreReps() {
        assertThat(best("100", 3, T).improvesOn(best("100", 2, T.minusSeconds(60)))).isTrue();
        assertThat(best("100", 2, T.minusSeconds(60)).improvesOn(best("100", 3, T))).isFalse();
    }

    @Test
    void theSameSetImprovesOnlyIfEarlier() {
        assertThat(best("100", 1, T).improvesOn(best("100.00", 1, T))).isFalse();
        assertThat(best("100", 1, T.minusSeconds(1)).improvesOn(best("100", 1, T))).isTrue();
        assertThat(best("100", 1, T.plusSeconds(1)).improvesOn(best("100", 1, T))).isFalse();
    }

    @Test
    void everyValueIsRequired() {
        assertThatThrownBy(() -> new SliceBest(null, BigDecimal.ONE, 1, T)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new SliceBest(UUID.randomUUID(), null, 1, T)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new SliceBest(UUID.randomUUID(), BigDecimal.ONE, 1, null))
                .isInstanceOf(NullPointerException.class);
    }
}
