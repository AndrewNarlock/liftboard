package com.liftboard.lifts.domain;

import com.liftboard.common.persistence.BaseEntity;
import com.liftboard.common.text.Text;
import com.liftboard.users.domain.Division;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * One logged lift at a gym.
 *
 * <p>It keeps a snapshot of the lifter when it was performed (age, body weight, division), so it
 * stays in the bracket it was set in (docs/PLAN.md section 4, "snapshot at lift time"). The snapshot
 * is private: others see only the derived age group and weight class.
 */
@Entity
@Table(name = "lifts")
public class Lift extends BaseEntity {

    /** Lightest accepted weight in kilograms. */
    public static final BigDecimal MIN_WEIGHT_KG = BigDecimal.ONE;
    /** Longest note. */
    public static final int MAX_NOTE_LENGTH = 280;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "gym_id", nullable = false, updatable = false)
    private UUID gymId;

    @Enumerated(EnumType.STRING)
    @Column(name = "lift_type", nullable = false, updatable = false)
    private LiftType liftType;

    @Column(name = "weight_kg", nullable = false, precision = 6, scale = 2, updatable = false)
    private BigDecimal weightKg;

    @Column(name = "reps", nullable = false, updatable = false)
    private short reps;

    @Column(name = "e1rm_kg", nullable = false, precision = 6, scale = 2, updatable = false)
    private BigDecimal e1rmKg;

    @Column(name = "bodyweight_kg_at_lift", nullable = false, precision = 5, scale = 2, updatable = false)
    private BigDecimal bodyweightKgAtLift;

    @Column(name = "age_at_lift", nullable = false, updatable = false)
    private short ageAtLift;

    @Enumerated(EnumType.STRING)
    @Column(name = "division_at_lift", nullable = false, updatable = false)
    private Division divisionAtLift;

    @Enumerated(EnumType.STRING)
    @Column(name = "verification_status", nullable = false)
    private VerificationStatus verificationStatus;

    @Column(name = "far_from_gym", updatable = false)
    private Boolean farFromGym;

    @Column(name = "note", updatable = false)
    private String note;

    @Column(name = "performed_at", nullable = false, updatable = false)
    private Instant performedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** For JPA only. */
    protected Lift() {
    }

    private Lift(UUID id, UUID userId, UUID gymId, LiftType liftType, BigDecimal weightKg, int reps,
            LifterSnapshot lifter, Boolean farFromGym, String note, Instant now) {
        super(id);
        this.userId = Objects.requireNonNull(userId, "userId");
        this.gymId = Objects.requireNonNull(gymId, "gymId");
        this.liftType = Objects.requireNonNull(liftType, "liftType");
        this.weightKg = checkWeight(liftType, weightKg);
        this.reps = (short) checkReps(reps);
        this.e1rmKg = Strength.estimateOneRepMax(this.weightKg, reps);
        Objects.requireNonNull(lifter, "lifter");
        this.bodyweightKgAtLift = lifter.bodyweightKg();
        this.ageAtLift = (short) lifter.age();
        this.divisionAtLift = lifter.division();
        this.verificationStatus = VerificationStatus.UNVERIFIED;
        this.farFromGym = farFromGym;
        this.note = checkNote(note);
        this.performedAt = Objects.requireNonNull(now, "now");
        this.createdAt = now;
    }

    /**
     * Logs a lift performed now. It always starts unverified.
     *
     * @param id the new id
     * @param userId who lifted
     * @param gymId where
     * @param liftType which lift
     * @param weightKg the weight, from {@link #MIN_WEIGHT_KG} to the lift's ceiling, at most 2 decimals
     * @param reps 1 to 10
     * @param lifter the lifter's age, body weight and division right now
     * @param farFromGym whether the phone was more than 300 m away, or {@code null} if unknown
     * @param note an optional note; cleaned, at most {@link #MAX_NOTE_LENGTH} characters
     * @param now the current time, used as the time of the lift
     * @return the new, unsaved lift
     * @throws IllegalArgumentException naming the field (first word of the message) that is out of range
     */
    public static Lift log(UUID id, UUID userId, UUID gymId, LiftType liftType, BigDecimal weightKg, int reps,
            LifterSnapshot lifter, Boolean farFromGym, String note, Instant now) {
        return new Lift(id, userId, gymId, liftType, weightKg, reps, lifter, farFromGym, note, now);
    }

    /**
     * Checks a weight for a lift.
     *
     * @param liftType the lift
     * @param weightKg the weight
     * @return the weight with 2 decimals
     * @throws IllegalArgumentException starting with {@code weightKg} if it is out of range or too precise
     */
    public static BigDecimal checkWeight(LiftType liftType, BigDecimal weightKg) {
        if (weightKg == null) {
            throw new IllegalArgumentException("weightKg is required");
        }
        if (weightKg.compareTo(MIN_WEIGHT_KG) < 0 || weightKg.compareTo(liftType.maxWeightKg()) > 0) {
            throw new IllegalArgumentException("weightKg must be between " + MIN_WEIGHT_KG + " and "
                    + liftType.maxWeightKg().toPlainString() + " kg for this lift");
        }
        if (weightKg.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("weightKg must have at most 2 decimals");
        }
        return weightKg.setScale(2, RoundingMode.UNNECESSARY);
    }

    /**
     * Checks a number of reps.
     *
     * @param reps the reps
     * @return the same value
     * @throws IllegalArgumentException starting with {@code reps} if it is not 1 to 10
     */
    public static int checkReps(int reps) {
        if (reps < Strength.MIN_REPS || reps > Strength.MAX_REPS) {
            throw new IllegalArgumentException("reps must be between " + Strength.MIN_REPS + " and " + Strength.MAX_REPS);
        }
        return reps;
    }

    /**
     * Cleans a note.
     *
     * @param note the raw note, or {@code null}
     * @return the cleaned note, or {@code null} if nothing is left
     * @throws IllegalArgumentException starting with {@code note} if it is too long
     */
    public static String checkNote(String note) {
        String cleaned = Text.multiLine(note);
        if (cleaned != null && cleaned.length() > MAX_NOTE_LENGTH) {
            throw new IllegalArgumentException("note must be at most " + MAX_NOTE_LENGTH + " characters");
        }
        return cleaned;
    }

    /** @return who lifted */
    public UUID userId() {
        return userId;
    }

    /** @return where */
    public UUID gymId() {
        return gymId;
    }

    /** @return which lift */
    public LiftType liftType() {
        return liftType;
    }

    /** @return the weight lifted, kilograms */
    public BigDecimal weightKg() {
        return weightKg;
    }

    /** @return the reps */
    public int reps() {
        return reps;
    }

    /** @return the estimated one-rep max, kilograms; the ranking score */
    public BigDecimal e1rmKg() {
        return e1rmKg;
    }

    /** @return the lifter's body weight at the time; private */
    public BigDecimal bodyweightKgAtLift() {
        return bodyweightKgAtLift;
    }

    /** @return the lifter's age at the time; private */
    public int ageAtLift() {
        return ageAtLift;
    }

    /** @return the lifter's division at the time */
    public Division divisionAtLift() {
        return divisionAtLift;
    }

    /** @return which board it is on */
    public VerificationStatus verificationStatus() {
        return verificationStatus;
    }

    /** @return whether the phone was far from the gym, if the app sent a location */
    public Optional<Boolean> farFromGym() {
        return Optional.ofNullable(farFromGym);
    }

    /** @return the note, if any */
    public Optional<String> note() {
        return Optional.ofNullable(note);
    }

    /** @return when it was lifted */
    public Instant performedAt() {
        return performedAt;
    }

    /** @return when it was saved */
    public Instant createdAt() {
        return createdAt;
    }

    /**
     * Returns the event that tells the leaderboard this lifter's best for this gym, lift and tier
     * may have changed.
     *
     * @return the outbox payload
     */
    public LiftChanged changed() {
        return new LiftChanged(userId, gymId, liftType, verificationStatus);
    }
}
