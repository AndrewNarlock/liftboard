package com.liftboard.lifts.repository;

import com.liftboard.lifts.domain.LiftBest;
import com.liftboard.lifts.domain.LiftCursor;
import com.liftboard.lifts.domain.LiftSummary;
import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.domain.ProgressPoint;
import com.liftboard.lifts.domain.VerificationStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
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
     * Returns a user's best of each lift on each board, with how many of that lift they logged.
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
                ORDER BY lift_type, verification_status, e1rm_kg DESC, performed_at, id
                """)
                .param("userId", userId)
                .query((rs, row) -> new LiftBest(LiftType.valueOf(rs.getString("lift_type")),
                        VerificationStatus.valueOf(rs.getString("verification_status")), rs.getBigDecimal("e1rm_kg"),
                        rs.getBigDecimal("weight_kg"), rs.getInt("reps"), rs.getObject("gym_id", UUID.class),
                        instant(rs, "performed_at"), rs.getLong("lift_count")))
                .list();
    }

    /**
     * Returns the best estimate of each lift per day since a time, oldest first: the points of a
     * progress chart.
     *
     * @param userId the user
     * @param since the first moment to include
     * @return the points
     */
    public List<ProgressPoint> progress(UUID userId, Instant since) {
        return jdbc.sql("""
                SELECT lift_type, (performed_at AT TIME ZONE 'UTC')::date AS day, max(e1rm_kg) AS best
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
