package com.liftboard.moderation.repository;

import com.liftboard.common.pagination.KeysetCursor;
import com.liftboard.moderation.domain.AuditEntry;
import com.liftboard.moderation.domain.OpenCase;
import com.liftboard.moderation.domain.ReportEntry;
import com.liftboard.moderation.domain.ReportReason;
import com.liftboard.moderation.domain.ReportStatus;
import com.liftboard.moderation.domain.ReportTargetType;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Reports and the audit log, in plain SQL (docs/adr/0015). The queue and the audit log join
 * {@code users} for usernames: read-only, like the feed's exception (docs/adr/0013).
 */
@Repository
public class ReportQueries {

    private final JdbcClient jdbc;

    /**
     * Creates the queries.
     *
     * @param jdbc the database client; it joins the caller's transaction
     */
    public ReportQueries(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Saves a report, unless the reporter already reported this target.
     *
     * @param id the new id
     * @param reporterId who reports
     * @param type what kind of target
     * @param targetId the target
     * @param targetUserId whose content it is
     * @param reason why
     * @param details the reporter's note, or {@code null}
     * @param now the current time
     * @return {@code true} if it was saved
     */
    public boolean insert(UUID id, UUID reporterId, ReportTargetType type, UUID targetId, UUID targetUserId,
            ReportReason reason, String details, Instant now) {
        return jdbc.sql("""
                INSERT INTO reports (id, reporter_id, target_type, target_id, target_user_id, reason, details,
                                     created_at)
                VALUES (:id, :reporter, :type, :target, :owner, :reason, :details, :now)
                ON CONFLICT (reporter_id, target_type, target_id) DO NOTHING
                """)
                .param("id", id)
                .param("reporter", reporterId)
                .param("type", type.name())
                .param("target", targetId)
                .param("owner", targetUserId)
                .param("reason", reason.name())
                .param("details", details)
                .param("now", utc(now))
                .update() == 1;
    }

    /**
     * Counts the different people with an open report on a target.
     *
     * @param type what kind of target
     * @param targetId the target
     * @return the count
     */
    public int openReporters(ReportTargetType type, UUID targetId) {
        return jdbc.sql("""
                SELECT count(DISTINCT reporter_id) FROM reports
                WHERE target_type = :type AND target_id = :target AND status = 'OPEN'
                """)
                .param("type", type.name())
                .param("target", targetId)
                .query(Integer.class)
                .single();
    }

    /**
     * Returns whether a moderator already looked at a target and kept it.
     *
     * @param type what kind of target
     * @param targetId the target
     * @return {@code true} if any report on it was dismissed
     */
    public boolean wasDismissed(ReportTargetType type, UUID targetId) {
        return jdbc.sql("""
                SELECT count(*) > 0 FROM reports
                WHERE target_type = :type AND target_id = :target AND status = 'DISMISSED'
                """)
                .param("type", type.name())
                .param("target", targetId)
                .query(Boolean.class)
                .single();
    }

    /**
     * Resolves every open report on a target.
     *
     * @param type what kind of target
     * @param targetId the target
     * @param outcome {@link ReportStatus#ACTIONED} or {@link ReportStatus#DISMISSED}
     * @param now the current time
     * @return how many reports were resolved
     */
    public int resolve(ReportTargetType type, UUID targetId, ReportStatus outcome, Instant now) {
        return jdbc.sql("""
                UPDATE reports SET status = :status, resolved_at = :now
                WHERE target_type = :type AND target_id = :target AND status = 'OPEN'
                """)
                .param("status", outcome.name())
                .param("now", utc(now))
                .param("type", type.name())
                .param("target", targetId)
                .update();
    }

    /**
     * Lists targets with open reports, the longest-waiting first (the 24-hour target).
     *
     * @param limit the most targets
     * @return one row per target
     */
    public List<OpenCase> openCases(int limit) {
        return jdbc.sql("""
                SELECT r.target_type, r.target_id, r.target_user_id, u.username, count(*) AS reports,
                       count(DISTINCT r.reporter_id) AS reporters, min(r.created_at) AS first_at,
                       max(r.created_at) AS last_at, array_agg(DISTINCT r.reason) AS reasons
                FROM reports r JOIN users u ON u.id = r.target_user_id
                WHERE r.status = 'OPEN'
                GROUP BY r.target_type, r.target_id, r.target_user_id, u.username
                ORDER BY first_at, r.target_id
                LIMIT :limit
                """)
                .param("limit", limit)
                .query((rs, row) -> new OpenCase(ReportTargetType.valueOf(rs.getString("target_type")),
                        rs.getObject("target_id", UUID.class), rs.getObject("target_user_id", UUID.class),
                        rs.getString("username"), rs.getInt("reports"), rs.getInt("reporters"),
                        instant(rs, "first_at"), instant(rs, "last_at"), reasons(rs.getArray("reasons"))))
                .list();
    }

    /**
     * Lists every report on a target, newest first.
     *
     * @param type what kind of target
     * @param targetId the target
     * @return the reports, with the reporters' usernames
     */
    public List<ReportEntry> reportsOn(ReportTargetType type, UUID targetId) {
        return jdbc.sql("""
                SELECT r.id, u.username AS reporter, r.reason, r.details, r.status, r.created_at, r.resolved_at
                FROM reports r JOIN users u ON u.id = r.reporter_id
                WHERE r.target_type = :type AND r.target_id = :target
                ORDER BY r.created_at DESC, r.id DESC
                """)
                .param("type", type.name())
                .param("target", targetId)
                .query((rs, row) -> new ReportEntry(rs.getObject("id", UUID.class), rs.getString("reporter"),
                        ReportReason.valueOf(rs.getString("reason")), rs.getString("details"),
                        ReportStatus.valueOf(rs.getString("status")), instant(rs, "created_at"),
                        nullableInstant(rs, "resolved_at")))
                .list();
    }

    /**
     * Counts open reports and finds the oldest.
     *
     * @return the count and the oldest report's time
     */
    public OpenSummary openSummary() {
        return jdbc.sql("SELECT count(*) AS open, min(created_at) AS oldest FROM reports WHERE status = 'OPEN'")
                .query((rs, row) -> new OpenSummary(rs.getLong("open"), nullableInstant(rs, "oldest")))
                .single();
    }

    /**
     * Counts targets of a user's that moderators acted on.
     *
     * @param userId whose content
     * @return the count
     */
    public int actionedTargetsOf(UUID userId) {
        return jdbc.sql("""
                SELECT count(DISTINCT (target_type, target_id)) FROM reports
                WHERE target_user_id = :user AND status = 'ACTIONED'
                """)
                .param("user", userId)
                .query(Integer.class)
                .single();
    }

    /**
     * Deletes every report a user made, when they delete their account.
     *
     * @param reporterId the user
     * @return how many were deleted
     */
    public int deleteByReporter(UUID reporterId) {
        return jdbc.sql("DELETE FROM reports WHERE reporter_id = :user").param("user", reporterId).update();
    }

    /**
     * Lists the reports a user made, for the data export. Never says who else reported.
     *
     * @param reporterId the user
     * @return their reports, newest first
     */
    public List<ExportedReport> exportFor(UUID reporterId) {
        return jdbc.sql("""
                SELECT target_type, target_id, reason, details, status, created_at FROM reports
                WHERE reporter_id = :user ORDER BY created_at DESC
                """)
                .param("user", reporterId)
                .query((rs, row) -> new ExportedReport(rs.getString("target_type"), rs.getObject("target_id", UUID.class),
                        rs.getString("reason"), rs.getString("details"), rs.getString("status"),
                        instant(rs, "created_at")))
                .list();
    }

    /**
     * Reads a page of the audit log, newest first, with the actor's username.
     *
     * @param before where the previous page ended, or {@code null}
     * @param limit the most rows
     * @return the entries
     */
    public List<AuditEntry> auditLog(KeysetCursor before, int limit) {
        JdbcClient.StatementSpec statement = jdbc.sql("""
                SELECT a.id, a.actor_id, u.username AS actor, a.action, a.target_type, a.target_id,
                       a.details::text AS details, a.created_at
                FROM audit_log a LEFT JOIN users u ON u.id = a.actor_id
                """
                + (before == null ? "" : " WHERE (a.created_at, a.id) < (:t, :id)")
                + " ORDER BY a.created_at DESC, a.id DESC LIMIT :limit")
                .param("limit", limit);
        if (before != null) {
            statement = statement.param("t", utc(before.time())).param("id", before.id());
        }
        return statement.query((rs, row) -> new AuditEntry(rs.getObject("id", UUID.class),
                rs.getObject("actor_id", UUID.class), rs.getString("actor"), rs.getString("action"),
                rs.getString("target_type"), rs.getString("target_id"), rs.getString("details"),
                instant(rs, "created_at"))).list();
    }

    /**
     * Reads the audit entries about one target, newest first.
     *
     * @param targetId the target's id as text
     * @param limit the most rows
     * @return the entries
     */
    public List<AuditEntry> auditFor(String targetId, int limit) {
        return jdbc.sql("""
                SELECT a.id, a.actor_id, u.username AS actor, a.action, a.target_type, a.target_id,
                       a.details::text AS details, a.created_at
                FROM audit_log a LEFT JOIN users u ON u.id = a.actor_id
                WHERE a.target_id = :target
                ORDER BY a.created_at DESC, a.id DESC LIMIT :limit
                """)
                .param("target", targetId)
                .param("limit", limit)
                .query((rs, row) -> new AuditEntry(rs.getObject("id", UUID.class), rs.getObject("actor_id", UUID.class),
                        rs.getString("actor"), rs.getString("action"), rs.getString("target_type"),
                        rs.getString("target_id"), rs.getString("details"), instant(rs, "created_at")))
                .list();
    }

    /**
     * Open reports at a glance.
     *
     * @param open how many reports are open
     * @param oldest when the oldest open one came in, or {@code null}
     */
    public record OpenSummary(long open, Instant oldest) {
    }

    /**
     * One report, as its reporter's data export lists it.
     *
     * @param targetType what kind of target
     * @param targetId the target
     * @param reason why
     * @param details the note, or {@code null}
     * @param status where it is
     * @param createdAt when
     */
    public record ExportedReport(String targetType, UUID targetId, String reason, String details, String status,
            Instant createdAt) {
    }

    private static List<ReportReason> reasons(Array array) throws SQLException {
        List<ReportReason> reasons = new ArrayList<>();
        if (array != null) {
            for (Object value : (Object[]) array.getArray()) {
                reasons.add(ReportReason.valueOf(value.toString()));
            }
        }
        return reasons;
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        return rs.getObject(column, OffsetDateTime.class).toInstant();
    }

    private static Instant nullableInstant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    private static OffsetDateTime utc(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
