package com.liftboard.lifts.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Exhaustive checks of the strength math (docs/PLAN.md section 6.3). */
class StrengthTest {

    @Test
    void aSingleIsTheWeightItself() {
        assertThat(Strength.estimateOneRepMax(new BigDecimal("142.5"), 1)).isEqualByComparingTo("142.50");
        assertThat(Strength.estimateOneRepMax(new BigDecimal("142.5"), 1).scale()).isEqualTo(2);
    }

    @Test
    void knownValuesFromTheEpleyFormula() {
        assertThat(Strength.estimateOneRepMax(new BigDecimal("100"), 5)).isEqualByComparingTo("116.67");
        assertThat(Strength.estimateOneRepMax(new BigDecimal("100"), 10)).isEqualByComparingTo("133.33");
        assertThat(Strength.estimateOneRepMax(new BigDecimal("60"), 3)).isEqualByComparingTo("66.00");
        assertThat(Strength.estimateOneRepMax(new BigDecimal("180"), 2)).isEqualByComparingTo("192.01");
    }

    @Test
    void everyWeightAndRepCountMatchesAnIndependentCalculation() {
        // Every weight from 1 kg to 600 kg in 0.25 kg steps, every rep count: 24,000 cases.
        for (int quarter = 4; quarter <= 2400; quarter++) {
            BigDecimal weight = BigDecimal.valueOf(quarter).divide(BigDecimal.valueOf(4), 2, RoundingMode.UNNECESSARY);
            BigDecimal previous = BigDecimal.ZERO;
            for (int reps = 1; reps <= 10; reps++) {
                BigDecimal estimate = Strength.estimateOneRepMax(weight, reps);
                BigDecimal factor = reps == 1 ? BigDecimal.ONE
                        : BigDecimal.ONE.add(new BigDecimal(reps).divide(new BigDecimal(30), 4, RoundingMode.HALF_UP));
                assertThat(estimate).isEqualByComparingTo(weight.multiply(factor).setScale(2, RoundingMode.HALF_UP));
                assertThat(estimate).as("never below the weight lifted").isGreaterThanOrEqualTo(weight);
                assertThat(estimate).as("more reps never lowers the estimate").isGreaterThanOrEqualTo(previous);
                previous = estimate;
            }
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 11, 100})
    void repsOutsideOneToTenAreRefused(int reps) {
        assertThatThrownBy(() -> Strength.estimateOneRepMax(BigDecimal.TEN, reps))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("reps");
    }

    @Test
    void weightMustBePositive() {
        assertThatThrownBy(() -> Strength.estimateOneRepMax(BigDecimal.ZERO, 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Strength.estimateOneRepMax(new BigDecimal("-5"), 3))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Strength.estimateOneRepMax(null, 3)).isInstanceOf(NullPointerException.class);
    }
}
