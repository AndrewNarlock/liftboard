package com.liftboard.auth.domain;

/**
 * What a staff member may do on the admin page (docs/adr/0016). Stored by name.
 */
public enum StaffRole {
    /** Reviews reports, hides content, removes lifts, decides gym submissions, bans and unbans. */
    MODERATOR,
    /** Everything a moderator can do, plus reading the audit log. */
    ADMIN;

    /**
     * Returns whether this role includes another.
     *
     * @param other the role asked for
     * @return {@code true} if this role may do everything {@code other} may
     */
    public boolean includes(StaffRole other) {
        return this == ADMIN || this == other;
    }
}
