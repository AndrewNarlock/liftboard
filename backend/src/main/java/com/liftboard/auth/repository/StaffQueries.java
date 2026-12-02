package com.liftboard.auth.repository;

import com.liftboard.auth.domain.StaffRole;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Database access for staff members (moderators and admins, docs/adr/0016). The TOTP secret is
 * stored encrypted; this class never sees it in the clear.
 */
@Repository
public class StaffQueries {

    private final JdbcClient jdbc;

    /**
     * Creates the queries.
     *
     * @param jdbc the database client
     */
    public StaffQueries(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Reads a staff member.
     *
     * @param userId the account
     * @return the staff record, or empty if the account is not staff
     */
    public Optional<StaffRecord> find(UUID userId) {
        return jdbc.sql("SELECT user_id, role, totp_secret, last_totp_step FROM staff_members WHERE user_id = :id")
                .param("id", userId)
                .query((rs, row) -> new StaffRecord(rs.getObject("user_id", UUID.class),
                        StaffRole.valueOf(rs.getString("role")), rs.getBytes("totp_secret"),
                        rs.getObject("last_totp_step", Long.class)))
                .optional();
    }

    /**
     * Reads a staff member's role.
     *
     * @param userId the account
     * @return the role, or empty if the account is not staff
     */
    public Optional<StaffRole> role(UUID userId) {
        return jdbc.sql("SELECT role FROM staff_members WHERE user_id = :id")
                .param("id", userId)
                .query((rs, row) -> StaffRole.valueOf(rs.getString("role")))
                .optional();
    }

    /**
     * Makes an account staff, or changes its role and secret if it already is. A new secret clears
     * the last used step.
     *
     * @param userId the account
     * @param role the role
     * @param encryptedSecret the TOTP secret, encrypted
     * @param now the current time
     */
    public void upsert(UUID userId, StaffRole role, byte[] encryptedSecret, Instant now) {
        jdbc.sql("""
                INSERT INTO staff_members (user_id, role, totp_secret, last_totp_step, created_at, updated_at)
                VALUES (:id, :role, :secret, NULL, :now, :now)
                ON CONFLICT (user_id) DO UPDATE
                    SET role = EXCLUDED.role, totp_secret = EXCLUDED.totp_secret, last_totp_step = NULL,
                        updated_at = EXCLUDED.updated_at
                """)
                .param("id", userId)
                .param("role", role.name())
                .param("secret", encryptedSecret)
                .param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
                .update();
    }

    /**
     * Removes an account from staff.
     *
     * @param userId the account
     * @return {@code true} if it was staff
     */
    public boolean delete(UUID userId) {
        return jdbc.sql("DELETE FROM staff_members WHERE user_id = :id").param("id", userId).update() == 1;
    }

    /**
     * Records that a TOTP step was used, but only if it is later than the last one. Two sign-ins
     * racing with the same code cannot both succeed.
     *
     * @param userId the account
     * @param step the step of the accepted code
     * @return {@code true} if this call claimed the step
     */
    public boolean claimStep(UUID userId, long step) {
        return jdbc.sql("""
                UPDATE staff_members SET last_totp_step = :step
                WHERE user_id = :id AND (last_totp_step IS NULL OR last_totp_step < :step)
                """)
                .param("id", userId)
                .param("step", step)
                .update() == 1;
    }

    /**
     * A staff member as stored.
     *
     * @param userId the account
     * @param role the role
     * @param encryptedSecret the TOTP secret, encrypted
     * @param lastTotpStep the step of the last accepted code, or {@code null}
     */
    public record StaffRecord(UUID userId, StaffRole role, byte[] encryptedSecret, Long lastTotpStep) {
    }
}
