package com.liftboard.users.domain;

import com.liftboard.common.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * One body-weight measurement. Private: other users only ever see the derived weight class.
 */
@Entity
@Table(name = "body_weight_log")
public class BodyWeightEntry extends BaseEntity {

    /** Lightest accepted weight in kilograms. */
    public static final BigDecimal MIN_KG = new BigDecimal("25");
    /** Heaviest accepted weight in kilograms. */
    public static final BigDecimal MAX_KG = new BigDecimal("350");

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "weight_kg", nullable = false, precision = 5, scale = 2, updatable = false)
    private BigDecimal weightKg;

    @Column(name = "recorded_at", nullable = false, updatable = false)
    private Instant recordedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** For JPA only. */
    protected BodyWeightEntry() {
    }

    /**
     * Records a measurement.
     *
     * @param id the new id
     * @param userId whose weight it is
     * @param weightKg kilograms between {@link #MIN_KG} and {@link #MAX_KG}; rounded to 2 decimals
     * @param recordedAt when it was measured
     * @param now the current time
     */
    public BodyWeightEntry(UUID id, UUID userId, BigDecimal weightKg, Instant recordedAt, Instant now) {
        super(id);
        BigDecimal rounded = Objects.requireNonNull(weightKg, "weightKg").setScale(2, RoundingMode.HALF_UP);
        if (rounded.compareTo(MIN_KG) < 0 || rounded.compareTo(MAX_KG) > 0) {
            throw new IllegalArgumentException("weightKg out of range");
        }
        this.userId = Objects.requireNonNull(userId, "userId");
        this.weightKg = rounded;
        this.recordedAt = Objects.requireNonNull(recordedAt, "recordedAt");
        this.createdAt = Objects.requireNonNull(now, "now");
    }

    /** @return whose weight it is */
    public UUID userId() {
        return userId;
    }

    /** @return the weight in kilograms, 2 decimals */
    public BigDecimal weightKg() {
        return weightKg;
    }

    /** @return when it was measured */
    public Instant recordedAt() {
        return recordedAt;
    }

    /** @return when it was saved */
    public Instant createdAt() {
        return createdAt;
    }
}
