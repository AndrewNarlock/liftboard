package com.liftboard.lifts.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.liftboard.users.domain.Division;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Rules for logging a lift: ranges, the snapshot, and what a new lift looks like. */
class LiftRulesTest {

    private static final Instant NOW = Instant.parse("2026-11-27T10:15:30.123456789Z");
    private static final LifterSnapshot LIFTER = new LifterSnapshot(new BigDecimal("82.4"), 31, Division.WOMEN);

    private static Lift log(LiftType type, String weight, int reps, String note) {
        return Lift.log(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), type, new BigDecimal(weight), reps, LIFTER,
                null, note, NOW);
    }

    @Test
    void aNewLiftIsUnverifiedWithItsEstimateAndSnapshot() {
        Lift lift = log(LiftType.SQUAT, "140", 5, "  felt good  ");

        assertThat(lift.verificationStatus()).isEqualTo(VerificationStatus.UNVERIFIED);
        // 140 × (1 + 0.1667) = 163.338, rounded to 163.34 (the factor is rounded to 4 decimals first).
        assertThat(lift.e1rmKg()).isEqualByComparingTo("163.34");
        assertThat(lift.weightKg()).isEqualByComparingTo("140.00");
        assertThat(lift.weightKg().scale()).isEqualTo(2);
        assertThat(lift.reps()).isEqualTo(5);
        assertThat(lift.bodyweightKgAtLift()).isEqualByComparingTo("82.40");
        assertThat(lift.ageAtLift()).isEqualTo(31);
        assertThat(lift.divisionAtLift()).isEqualTo(Division.WOMEN);
        assertThat(lift.performedAt()).isEqualTo(NOW);
        assertThat(lift.createdAt()).isEqualTo(NOW);
        assertThat(lift.note()).contains("felt good");
        assertThat(lift.farFromGym()).isEmpty();
        assertThat(lift.changed()).isEqualTo(new LiftChanged(lift.userId(), lift.gymId(), LiftType.SQUAT,
                VerificationStatus.UNVERIFIED));
    }

    @ParameterizedTest
    @EnumSource(LiftType.class)
    void eachLiftAcceptsUpToItsCeilingAndNoMore(LiftType type) {
        assertThat(log(type, type.maxWeightKg().toPlainString(), 1, null).weightKg())
                .isEqualByComparingTo(type.maxWeightKg());
        BigDecimal over = type.maxWeightKg().add(new BigDecimal("0.01"));
        assertThatThrownBy(() -> log(type, over.toPlainString(), 1, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageStartingWith("weightKg ");
    }

    @Test
    void ceilingsSitAboveRealRecordsAndWithinTheDatabaseLimit() {
        assertThat(LiftType.SQUAT.maxWeightKg()).isEqualByComparingTo("600");
        assertThat(LiftType.BENCH.maxWeightKg()).isEqualByComparingTo("450");
        assertThat(LiftType.DEADLIFT.maxWeightKg()).isEqualByComparingTo("600");
    }

    @Test
    void onlyTheBigThreeAreRanked() {
        assertThat(LiftType.values()).containsExactly(LiftType.SQUAT, LiftType.BENCH, LiftType.DEADLIFT);
    }

    @Test
    void weightsAreCheckedForRangeAndPrecision() {
        assertThat(log(LiftType.BENCH, "1", 1, null).weightKg()).isEqualByComparingTo("1.00");
        assertThat(log(LiftType.BENCH, "102.06", 1, null).weightKg()).isEqualByComparingTo("102.06");
        assertThatThrownBy(() -> log(LiftType.BENCH, "0.99", 1, null)).hasMessageStartingWith("weightKg ");
        assertThatThrownBy(() -> log(LiftType.BENCH, "100.125", 1, null)).hasMessageContaining("2 decimals");
        assertThatThrownBy(() -> Lift.checkWeight(LiftType.BENCH, null)).hasMessageStartingWith("weightKg ");
        // Trailing zeros are not extra precision.
        assertThat(Lift.checkWeight(LiftType.BENCH, new BigDecimal("100.5000"))).isEqualByComparingTo("100.50");
    }

    @Test
    void repsMustBeOneToTen() {
        assertThat(Lift.checkReps(1)).isEqualTo(1);
        assertThat(Lift.checkReps(10)).isEqualTo(10);
        assertThatThrownBy(() -> Lift.checkReps(0)).hasMessageStartingWith("reps ");
        assertThatThrownBy(() -> Lift.checkReps(11)).hasMessageStartingWith("reps ");
    }

    @Test
    void notesAreCleanedAndLimited() {
        assertThat(Lift.checkNote(null)).isNull();
        assertThat(Lift.checkNote("   ")).isNull();
        assertThat(Lift.checkNote("belt‮on")).isEqualTo("belton");
        assertThat(Lift.checkNote("x".repeat(280))).hasSize(280);
        assertThatThrownBy(() -> Lift.checkNote("x".repeat(281))).hasMessageStartingWith("note ");
    }

    @Test
    void theFarFromGymSignalIsKeptWhenKnown() {
        Lift far = Lift.log(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), LiftType.BENCH, BigDecimal.TEN, 1,
                LIFTER, true, null, NOW);
        assertThat(far.farFromGym()).contains(true);
    }

    @Test
    void theSnapshotChecksItsRangesAndNeverPrintsPrivateValues() {
        assertThatThrownBy(() -> new LifterSnapshot(new BigDecimal("24.99"), 30, Division.MEN))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new LifterSnapshot(new BigDecimal("350.01"), 30, Division.MEN))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new LifterSnapshot(new BigDecimal("80"), 17, Division.MEN))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new LifterSnapshot(new BigDecimal("80"), 121, Division.MEN))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(LIFTER.toString()).doesNotContain("82").doesNotContain("31").contains("WOMEN");
        assertThat(new LifterSnapshot(new BigDecimal("80.555"), 30, Division.MEN).bodyweightKg())
                .isEqualByComparingTo("80.56");
    }

    @Test
    void liftChangedNeedsEveryValue() {
        assertThatThrownBy(() -> new LiftChanged(null, UUID.randomUUID(), LiftType.SQUAT, VerificationStatus.VERIFIED))
                .isInstanceOf(NullPointerException.class);
        assertThat(LiftChanged.EVENT_TYPE).isEqualTo("lift.changed");
    }

    @Test
    void historyCursorsRoundTripAtDatabasePrecisionAndRejectGarbage() {
        UUID id = UUID.randomUUID();
        LiftCursor cursor = new LiftCursor(NOW, id);
        LiftCursor back = LiftCursor.decode(cursor.encode());

        assertThat(back.id()).isEqualTo(id);
        assertThat(back.performedAt()).isEqualTo(Instant.parse("2026-11-27T10:15:30.123456Z"));
        assertThatThrownBy(() -> LiftCursor.decode("nope")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> LiftCursor.decode(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> LiftCursor.decode("x".repeat(201))).isInstanceOf(IllegalArgumentException.class);
        String wrongVersion = java.util.Base64.getUrlEncoder().encodeToString(("b1|1|" + id).getBytes());
        assertThatThrownBy(() -> LiftCursor.decode(wrongVersion)).isInstanceOf(IllegalArgumentException.class);
    }
}
