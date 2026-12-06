package com.liftboard.progress.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The level curve from docs/PLAN.md section 18.2. */
class LevelsTest {

    @Test
    void eachLevelCostsTheFormula() {
        assertThat(Levels.cost(1)).isEqualTo(100);
        // 100 + 25 × 1^1.3
        assertThat(Levels.cost(2)).isEqualTo(125);
        // 100 + 25 × 98^1.3, as written in the plan
        assertThat(Levels.cost(99)).isEqualTo(9_795);
        assertThat(Levels.cost(998)).isEqualTo(197_908);
    }

    @Test
    void eachLevelCostsMoreThanTheOneBefore() {
        for (int level = 2; level < Levels.MAX_LEVEL; level++) {
            assertThat(Levels.cost(level)).as("level %d", level).isGreaterThan(Levels.cost(level - 1));
        }
    }

    @Test
    void thresholdsAddUpTheCosts() {
        assertThat(Levels.startOf(1)).isZero();
        assertThat(Levels.startOf(2)).isEqualTo(100);
        assertThat(Levels.startOf(3)).isEqualTo(225);
        long sum = 0;
        for (int level = 1; level < Levels.MAX_LEVEL; level++) {
            sum += Levels.cost(level);
        }
        assertThat(Levels.startOf(Levels.MAX_LEVEL)).isEqualTo(sum).isEqualTo(85_944_152L);
    }

    @Test
    void theLevelForATotalIsTheHighestThresholdReached() {
        assertThat(Levels.levelFor(0)).isEqualTo(1);
        assertThat(Levels.levelFor(99)).isEqualTo(1);
        assertThat(Levels.levelFor(100)).isEqualTo(2);
        assertThat(Levels.levelFor(224)).isEqualTo(2);
        assertThat(Levels.levelFor(225)).isEqualTo(3);
        for (int level = 2; level <= Levels.MAX_LEVEL; level += 37) {
            assertThat(Levels.levelFor(Levels.startOf(level))).isEqualTo(level);
            assertThat(Levels.levelFor(Levels.startOf(level) - 1)).isEqualTo(level - 1);
        }
    }

    @Test
    void nothingGoesPastLevel999OrBelowLevel1() {
        assertThat(Levels.levelFor(Levels.startOf(Levels.MAX_LEVEL))).isEqualTo(999);
        assertThat(Levels.levelFor(Long.MAX_VALUE)).isEqualTo(999);
        assertThat(Levels.levelFor(-50)).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1000})
    void levelsOutsideTheRangeAreRefused(int level) {
        assertThatThrownBy(() -> Levels.startOf(level)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void thereIsNoCostPastTheTop() {
        assertThatThrownBy(() -> Levels.cost(999)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Levels.cost(0)).isInstanceOf(IllegalArgumentException.class);
    }
}
