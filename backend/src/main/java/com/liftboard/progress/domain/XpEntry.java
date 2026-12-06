package com.liftboard.progress.domain;

import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/**
 * One XP entry in the ledger. Only one entry that has not been taken back can exist per user,
 * source and key, so a repeated event never pays twice.
 *
 * @param source where it came from
 * @param sourceKey what it was for, such as a lift id or a local date
 * @param liftId the lift it belongs to, or {@code null}; deleting the lift takes it back
 * @param localDate the lifter's local date it counts toward for daily limits, or {@code null}
 * @param amount the XP
 */
public record XpEntry(XpSource source, String sourceKey, UUID liftId, LocalDate localDate, int amount) {

    /** Checks the values. */
    public XpEntry {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(sourceKey, "sourceKey");
        if (amount < 0) {
            throw new IllegalArgumentException("amount must not be negative");
        }
    }
}
