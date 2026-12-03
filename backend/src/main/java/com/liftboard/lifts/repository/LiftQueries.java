package com.liftboard.lifts.repository;

import com.liftboard.common.pagination.KeysetCursor;
import com.liftboard.lifts.domain.LiftBest;
import com.liftboard.lifts.domain.LiftCursor;
import com.liftboard.lifts.domain.LiftSummary;
import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.domain.ModeratedLift;
import com.liftboard.lifts.domain.ProgressPoint;
import com.liftboard.lifts.domain.VerificationStatus;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Lift lists and stats, in plain SQL: keyset pages, best-per-group and per-day maximums are simpler
 * and faster here than in JPQL. None of these queries read the private snapshot columns.
 */
@Repository
public class LiftQueries {

    private static final String SUMMARY_COLUMNS =
            "id, gym_id, lift_type, weight_kg, reps, e1rm_kg, verification_status, performed_at, note";

    private final JdbcClient jdbc;

    /**
     * Creates the queries.
     *
     * @param jdbc the database client
     */
    public LiftQueries(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Returns the owner of a lift the viewer may report: someone else's lift, by a live, unbanned
     * lifter, that the viewer can see on a board or in the lifter's history. A block does not stop a
     * report, because boards still show blocked lifters' rows.
     *
     * @param viewer the viewer
     * @param liftId the lift
     * @return the owner, or empty
     */
    public Optional<UUID> reportableOwner(UUID viewer, UUID liftId) {
        return jdbc.sql("""
                SELECT l.user_id FROM lifts l JOIN users u ON u.id = l.user_id
                WHERE l.id = :lift AND l.user_id <> :viewer AND u.deleted_at IS NULL AND u.banned_at IS NULL
                  AND (u.show_on_leaderboards OR u.profile_visibility = 'PUBLIC'
                       OR EXISTS (SELECT 1 FROM follows f WHERE f.follower_id = :viewer AND f.followee_id = u.id
                                  AND f.status = 'ACCEPTED'))
                """)
                .param("viewer", viewer)
                .param("lift", liftId)
                .query(UUID.class)
                .optional();
    }

    /**
     * Reads a lift for a moderator.
     *
     * @param liftId the lift
     * @return the lift, or empty if it was deleted
     */
    public Optional<ModeratedLift> forModeration(UUID liftId) {
        return jdbc.sql(MODERATED_LIFT + " WHERE l.id = :lift")
                .param("lift", liftId)
                .query(LiftQueries::moderatedLift)
                .optional();
    }

    /**
     * Lists flagged lifts no moderator has checked yet: logged more than 300 m from the gym, newest
     * first.
     *
     * @param after where the previous page ended (created time and id), or {@code null}
     * @param limit the most rows
     * @return the lifts
     */
    public List<ModeratedLift> flagged(KeysetCursor after, int limit) {
        JdbcClient.StatementSpec statement = jdbc.sql(MODERATED_LIFT
                        + " WHERE l.far_from_gym AND l.reviewed_at IS NULL"
                        + (after == null ? "" : " AND (l.created_at, l.id) < (:t, :id)")
                        + " ORDER BY l.created_at DESC, l.id DESC LIMIT :limit")
                .param("limit", limit);
        if (after != null) {
            statement = statement.param("t", OffsetDateTime.ofInstant(after.time(), ZoneOffset.UTC))
                    .param("id", after.id());
        }
        return statement.query(LiftQueries::moderatedLift).list();
    }

    /**
     * Counts flagged lifts no moderator has checked yet.
     *
     * @return the count
     */
    public long countFlagged() {
        return jdbc.sql("SELECT count(*) FROM lifts WHERE far_from_gym AND reviewed_at IS NULL")
                .query(Long.class)
                .single();
    }

    /**
     * Records that a moderator checked a lift and kept it.
     *
     * @param liftId the lift
     * @param now the current time
     * @return {@code true} if the lift exists
     */
    public boolean markReviewed(UUID liftId, Instant now) {
        return jdbc.sql("UPDATE lifts SET reviewed_at = :now WHERE id = :lift")
                .param("lift", liftId)
                .param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
                .update() == 1;
    }

    private static final String MODERATED_LIFT = """
            SELECT l.id, l.user_id, u.username, l.gym_id, g.name AS gym_name, l.lift_type, l.weight_kg, l.reps,
                   l.e1rm_kg, l.verification_status, l.far_from_gym, l.note, l.performed_at, l.created_at,
                   l.reviewed_at
            FROM lifts l JOIN users u ON u.id = l.user_id JOIN gyms g ON g.id = l.gym_id
            """;

    private static ModeratedLift moderatedLift(ResultSet rs, int row) throws SQLException {
        OffsetDateTime reviewed = rs.getObject("reviewed_at", OffsetDateTime.class);
        return new ModeratedLift(rs.getObject("id", UUID.class), rs.getObject("user_id", UUID.class),
                rs.getString("username"), rs.getObject("gym_id", UUID.class), rs.getString("gym_name"),
                LiftType.valueOf(rs.getString("lift_type")), rs.getBigDecimal("weight_kg"), rs.getInt("reps"),
                rs.getBigDecimal("e1rm_kg"), VerificationStatus.valueOf(rs.getString("verification_status")),
                rs.getObject("far_from_gym", Boolean.class), rs.getString("note"), instant(rs, "performed_at"),
                instant(rs, "created_at"), reviewed == null ? null : reviewed.toInstant());
    }


    /**
     * Holds a lock on this user's lift logging until the transaction ends, so two requests at once
     * cannot both slip under the daily limit.
     *
     * @param userId the user
     */
    public void lockLogging(UUID userId) {
        jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended(:key, 0))")
                .param("key", "lifts:" + userId)
                .query()
                .listOfRows();
    }

    /**
     * Returns a page of a user's lifts, newest first.
     *
     * @param userId the user
     * @param after where the previous page ended, or {@code null}
     * @param limit the most rows
     * @return the lifts
     */
    public List<LiftSummary> history(UUID userId, LiftCursor after, int limit) {
        String sql = "SELECT " + SUMMARY_COLUMNS + " FROM lifts WHERE user_id = :userId"
                + (after == null ? "" : " AND (performed_at, id) < (:t, :id)")
                + " ORDER BY performed_at DESC, id DESC LIMIT :limit";
        JdbcClient.StatementSpec statement = jdbc.sql(sql).param("userId", userId).param("limit", limit);
        if (after != null) {
            statement = statement.param("t", utc(after.performedAt())).param("id", after.id());
        }
        return statement.query(LiftQueries::summary).list();
    }

    /**
     * Returns a user's best of each lift on each board (the heaviest, then the most reps), with how
     * many of that lift they logged.
     *
     * @param userId the user
     * @return at most one row per lift and board
     */
    public List<LiftBest> bests(UUID userId) {
        return jdbc.sql("""
                SELECT DISTINCT ON (lift_type, verification_status)
                       lift_type, verification_status, e1rm_kg, weight_kg, reps, gym_id, performed_at,
                       count(*) OVER (PARTITION BY lift_type) AS lift_count
                FROM lifts
                WHERE user_id = :userId
                ORDER BY lift_type, verification_status, weight_kg DESC, reps DESC, performed_at, id
                """)
                .param("userId", userId)
                .query((rs, row) -> new LiftBest(LiftType.valueOf(rs.getString("lift_type")),
                        VerificationStatus.valueOf(rs.getString("verification_status")), rs.getBigDecimal("e1rm_kg"),
                        rs.getBigDecimal("weight_kg"), rs.getInt("reps"), rs.getObject("gym_id", UUID.class),
                        instant(rs, "performed_at"), rs.getLong("lift_count")))
                .list();
    }

    /**
     * Returns the heaviest weight of each lift per day since a time, oldest first: the points of a
     * progress chart.
     *
     * @param userId the user
     * @param since the first moment to include
     * @return the points
     */
    public List<ProgressPoint> progress(UUID userId, Instant since) {
        return jdbc.sql("""
                SELECT lift_type, (performed_at AT TIME ZONE 'UTC')::date AS day, max(weight_kg) AS best
                FROM lifts
                WHERE user_id = :userId AND performed_at >= :since
                GROUP BY lift_type, day
                ORDER BY lift_type, day
                """)
                .param("userId", userId)
                .param("since", utc(since))
                .query((rs, row) -> new ProgressPoint(LiftType.valueOf(rs.getString("lift_type")),
                        rs.getObject("day", java.time.LocalDate.class), rs.getBigDecimal("best")))
                .list();
    }

    private static LiftSummary summary(ResultSet rs, int row) throws SQLException {
        return new LiftSummary(rs.getObject("id", UUID.class), rs.getObject("gym_id", UUID.class),
                LiftType.valueOf(rs.getString("lift_type")), rs.getBigDecimal("weight_kg"), rs.getInt("reps"),
                rs.getBigDecimal("e1rm_kg"), VerificationStatus.valueOf(rs.getString("verification_status")),
                instant(rs, "performed_at"), rs.getString("note"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        return rs.getObject(column, OffsetDateTime.class).toInstant();
    }

    private static OffsetDateTime utc(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
