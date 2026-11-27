package com.liftboard.leaderboard.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;

/** How far back a board looks (docs/PLAN.md section 5.3). Calendar periods are in UTC. */
public enum TimeRange {
    /** Every lift ever logged. */
    ALL_TIME,
    /** Lifts since 1 January of the current year. */
    THIS_YEAR,
    /** Lifts since the 1st of the current month. */
    THIS_MONTH;

    /**
     * Returns when the range starts.
     *
     * @param now the current time
     * @return the start, or empty for all time
     */
    public Optional<Instant> since(Instant now) {
        LocalDate today = LocalDate.ofInstant(now, ZoneOffset.UTC);
        return switch (this) {
            case ALL_TIME -> Optional.empty();
            case THIS_YEAR -> Optional.of(today.withDayOfYear(1).atStartOfDay(ZoneOffset.UTC).toInstant());
            case THIS_MONTH -> Optional.of(today.withDayOfMonth(1).atStartOfDay(ZoneOffset.UTC).toInstant());
        };
    }
}
