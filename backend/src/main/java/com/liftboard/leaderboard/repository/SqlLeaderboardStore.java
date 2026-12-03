package com.liftboard.leaderboard.repository;

import com.liftboard.leaderboard.domain.AgeGroup;
import com.liftboard.leaderboard.domain.BoardCursor;
import com.liftboard.leaderboard.domain.BoardEntry;
import com.liftboard.leaderboard.domain.BoardEntry.TotalParts;
import com.liftboard.leaderboard.domain.BoardPage;
import com.liftboard.leaderboard.domain.BoardQuery;
import com.liftboard.leaderboard.domain.Brackets;
import com.liftboard.leaderboard.domain.HeldRecord;
import com.liftboard.leaderboard.domain.LeaderboardStore;
import com.liftboard.leaderboard.domain.RecordHolder;
import com.liftboard.leaderboard.domain.SliceBest;
import com.liftboard.leaderboard.domain.WeightClass;
import com.liftboard.lifts.domain.LiftChanged;
import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.domain.VerificationStatus;
import com.liftboard.users.domain.Division;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Rankings straight from PostgreSQL (docs/PLAN.md section 12, docs/adr/0010).
 *
 * <p>Boards are computed from {@code lifts} on every read, so they are never stale: one pass over
 * the board's slice of the {@code lifts_board} index keeps each lifter's best matching lift
 * ({@code DISTINCT ON}), then a window function numbers the rows. A gym's slice is small (thousands of
 * lifts at most), so this stays well inside the 100 ms target.
 *
 * <p>Record holders and records held come from {@code gym_records}, which {@link #refresh} keeps
 * equal to "each lifter's best per gym, lift and tier".
 *
 * <p>This class reads {@code users} (to leave out hidden and deleted lifters and to show names) and
 * {@code lifts}, which belong to other features. That is a deliberate, read-only exception recorded
 * in docs/adr/0010: ranking must filter in the same query to keep ranks and pages correct.
 * Every value is a bound parameter; only fixed SQL fragments are concatenated.
 */
@Repository
public class SqlLeaderboardStore implements LeaderboardStore {

    private static final String VISIBLE = "u.deleted_at IS NULL AND u.banned_at IS NULL AND u.show_on_leaderboards";

    private final JdbcClient jdbc;
    private final Clock clock;

    /**
     * Creates the store.
     *
     * @param jdbc the database client
     * @param clock the application clock
     */
    public SqlLeaderboardStore(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Override
    public BoardPage page(BoardQuery query, BoardCursor after, int limit) {
        Map<String, Object> params = new LinkedHashMap<>();
        String selection = "TRUE";
        if (after != null) {
            selection = "(score < :cs OR (score = :cs AND (tie_reps < :cr OR (tie_reps = :cr"
                    + " AND (achieved_at > :ct OR (achieved_at = :ct AND user_id > :cu))))))";
            params.put("cs", after.scoreKg());
            params.put("cr", after.reps());
            params.put("ct", utc(after.achievedAt()));
            params.put("cu", after.userId());
        }
        boolean withViewer = query.viewerId() != null;
        List<Ranked> result = run(query, selection, limit + 1, params, withViewer);
        // UNION ALL keeps no order, so the page rows are sorted again.
        List<BoardEntry> rows = result.stream().filter(r -> !r.viewerRow()).map(Ranked::entry)
                .sorted(Comparator.comparingLong(BoardEntry::rank)).toList();
        BoardEntry viewer = result.stream().filter(Ranked::viewerRow).map(Ranked::entry).findFirst().orElse(null);
        boolean more = rows.size() > limit;
        List<BoardEntry> page = more ? rows.subList(0, limit) : rows;
        return new BoardPage(page, more ? page.getLast().cursor() : null, viewer);
    }

    @Override
    public Optional<BoardEntry> entryOf(BoardQuery query, UUID userId) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("who", userId);
        return run(query, "user_id = :who", 1, params).stream().findFirst();
    }

    @Override
    public Optional<BoardEntry> entryWithout(BoardQuery query, UUID userId, UUID liftId) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("who", userId);
        params.put("excludedLift", liftId);
        return run(query, "user_id = :who", 1, params, false, " AND l.id <> :excludedLift").stream()
                .map(Ranked::entry).findFirst();
    }

    @Override
    public Optional<BoardEntry> leaderExcluding(BoardQuery query, UUID userId) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("who", userId);
        return run(query, "user_id <> :who", 1, params).stream().findFirst();
    }

    @Override
    public List<RecordHolder> recordHolders(UUID gymId, VerificationStatus tier) {
        return jdbc.sql("""
                SELECT DISTINCT ON (r.lift_type)
                       r.lift_type, r.user_id, r.achieved_at, l.weight_kg, l.reps, l.e1rm_kg,
                       u.username, u.display_name, u.avatar_key
                FROM gym_records r
                JOIN users u ON u.id = r.user_id
                JOIN lifts l ON l.id = r.best_lift_id
                WHERE r.gym_id = :gym AND r.verification_status = :tier
                  AND u.deleted_at IS NULL AND u.banned_at IS NULL AND u.show_on_leaderboards
                ORDER BY r.lift_type, r.best_weight_kg DESC, r.best_reps DESC, r.achieved_at, r.user_id
                """)
                .param("gym", gymId)
                .param("tier", tier.name())
                .query((rs, row) -> new RecordHolder(LiftType.valueOf(rs.getString("lift_type")), tier,
                        rs.getObject("user_id", UUID.class), rs.getString("username"), rs.getString("display_name"),
                        rs.getString("avatar_key"), rs.getBigDecimal("e1rm_kg"), rs.getBigDecimal("weight_kg"),
                        rs.getInt("reps"), instant(rs, "achieved_at")))
                .list();
    }

    @Override
    public List<HeldRecord> recordsHeldBy(UUID userId) {
        // A record is held when no visible lifter ranks above on the same all-time board, using the
        // same order as the boards: heavier weight, then more reps, then earlier lift, then lower user id.
        return jdbc.sql("""
                SELECT r.gym_id, r.lift_type, r.verification_status, r.best_weight_kg, r.best_reps, r.achieved_at
                FROM gym_records r
                JOIN users me ON me.id = r.user_id
                WHERE r.user_id = :user AND me.deleted_at IS NULL AND me.banned_at IS NULL AND me.show_on_leaderboards
                  AND NOT EXISTS (
                      SELECT 1 FROM gym_records o
                      JOIN users ou ON ou.id = o.user_id
                      WHERE o.gym_id = r.gym_id AND o.lift_type = r.lift_type
                        AND o.verification_status = r.verification_status AND o.user_id <> r.user_id
                        AND ou.deleted_at IS NULL AND ou.banned_at IS NULL AND ou.show_on_leaderboards
                        AND (o.best_weight_kg > r.best_weight_kg
                             OR (o.best_weight_kg = r.best_weight_kg
                                 AND (o.best_reps > r.best_reps
                                      OR (o.best_reps = r.best_reps
                                          AND (o.achieved_at < r.achieved_at
                                               OR (o.achieved_at = r.achieved_at AND o.user_id < r.user_id)))))))
                ORDER BY r.achieved_at DESC, r.gym_id, r.lift_type
                """)
                .param("user", userId)
                .query((rs, row) -> new HeldRecord(rs.getObject("gym_id", UUID.class),
                        LiftType.valueOf(rs.getString("lift_type")),
                        VerificationStatus.valueOf(rs.getString("verification_status")),
                        rs.getBigDecimal("best_weight_kg"), rs.getInt("best_reps"), instant(rs, "achieved_at")))
                .list();
    }

    @Override
    public void refresh(LiftChanged change) {
        // Serializes refreshes of the same slice, so a slower, older refresh can never overwrite a
        // newer one; each statement then reads the latest committed lifts.
        jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended(:key, 0))")
                .param("key", "gym_records:" + change.gymId() + ":" + change.liftType() + ":" + change.userId() + ":"
                        + change.verificationStatus())
                .query()
                .listOfRows();
        String slice = "gym_id = :gym AND lift_type = :lift AND user_id = :user AND verification_status = :tier";
        jdbc.sql("DELETE FROM gym_records WHERE " + slice
                        + " AND NOT EXISTS (SELECT 1 FROM lifts WHERE " + slice + ")")
                .params(sliceParams(change))
                .update();
        jdbc.sql("INSERT INTO gym_records (gym_id, lift_type, user_id, verification_status, best_lift_id,"
                        + " best_weight_kg, best_reps, achieved_at, updated_at)"
                        + " SELECT gym_id, lift_type, user_id, verification_status, id, weight_kg, reps, performed_at, :now"
                        + " FROM lifts WHERE " + slice
                        + " ORDER BY weight_kg DESC, reps DESC, performed_at, id LIMIT 1"
                        + " ON CONFLICT (gym_id, lift_type, user_id, verification_status) DO UPDATE"
                        + " SET best_lift_id = EXCLUDED.best_lift_id, best_weight_kg = EXCLUDED.best_weight_kg,"
                        + " best_reps = EXCLUDED.best_reps,"
                        + " achieved_at = EXCLUDED.achieved_at, updated_at = EXCLUDED.updated_at"
                        + " WHERE gym_records.best_lift_id IS DISTINCT FROM EXCLUDED.best_lift_id")
                .params(sliceParams(change))
                .param("now", utc(clock.instant()))
                .update();
    }

    @Override
    public Optional<SliceBest> bestOf(LiftChanged slice) {
        return jdbc.sql("""
                SELECT best_lift_id, best_weight_kg, best_reps, achieved_at FROM gym_records
                WHERE gym_id = :gym AND lift_type = :lift AND user_id = :user AND verification_status = :tier
                """)
                .params(sliceParams(slice))
                .query((rs, row) -> new SliceBest(rs.getObject("best_lift_id", UUID.class),
                        rs.getBigDecimal("best_weight_kg"), rs.getInt("best_reps"), instant(rs, "achieved_at")))
                .optional();
    }

    @Override
    public List<UUID> passedBy(LiftChanged slice, SliceBest before, SliceBest after, int limit) {
        // "Ranks below" and "ranks above" use the boards' order: weight, then reps, then earlier
        // lift, then user id.
        String belowNew = "(o.best_weight_kg < :newScore OR (o.best_weight_kg = :newScore"
                + " AND (o.best_reps < :newReps OR (o.best_reps = :newReps"
                + " AND (o.achieved_at > :newAt OR (o.achieved_at = :newAt AND o.user_id > :user))))))";
        String aboveOld = before == null ? "TRUE"
                : "(o.best_weight_kg > :oldScore OR (o.best_weight_kg = :oldScore"
                        + " AND (o.best_reps > :oldReps OR (o.best_reps = :oldReps"
                        + " AND (o.achieved_at < :oldAt OR (o.achieved_at = :oldAt AND o.user_id < :user))))))";
        Map<String, Object> params = new LinkedHashMap<>(sliceParams(slice));
        params.put("newScore", after.scoreKg());
        params.put("newReps", after.reps());
        params.put("newAt", utc(after.achievedAt()));
        if (before != null) {
            params.put("oldScore", before.scoreKg());
            params.put("oldReps", before.reps());
            params.put("oldAt", utc(before.achievedAt()));
        }
        params.put("limit", limit);
        return jdbc.sql("SELECT o.user_id FROM gym_records o JOIN users ou ON ou.id = o.user_id"
                        + " WHERE o.gym_id = :gym AND o.lift_type = :lift AND o.verification_status = :tier"
                        + " AND o.user_id <> :user AND ou.deleted_at IS NULL AND ou.banned_at IS NULL"
                        + " AND ou.show_on_leaderboards AND " + belowNew + " AND " + aboveOld
                        + " AND EXISTS (SELECT 1 FROM users me WHERE me.id = :user AND me.deleted_at IS NULL"
                        + " AND me.banned_at IS NULL AND me.show_on_leaderboards)"
                        + " AND NOT EXISTS (SELECT 1 FROM blocks b WHERE (b.blocker_id = :user AND b.blocked_id = o.user_id)"
                        + " OR (b.blocker_id = o.user_id AND b.blocked_id = :user))"
                        + " ORDER BY o.best_weight_kg DESC, o.best_reps DESC, o.achieved_at, o.user_id LIMIT :limit")
                .params(params)
                .query(UUID.class)
                .list();
    }

    /**
     * Builds and runs the board query.
     *
     * @param query the board
     * @param selection a fixed SQL condition on the ranked rows (columns: score, tie_reps, achieved_at, user_id)
     * @param limit the most rows
     * @param params values for the selection
     * @return the selected rows in rank order
     */
    private List<BoardEntry> run(BoardQuery query, String selection, int limit, Map<String, Object> params) {
        return run(query, selection, limit, params, false).stream().map(Ranked::entry).toList();
    }

    /**
     * Builds and runs the board query. With {@code withViewer}, the viewer's own row is selected too,
     * from the same ranking (the CTE is computed once), and comes back flagged.
     */
    private List<Ranked> run(BoardQuery query, String selection, int limit, Map<String, Object> params,
            boolean withViewer) {
        return run(query, selection, limit, params, withViewer, "");
    }

    /**
     * As above, with a fixed extra SQL condition on {@code lifts l} (its values already in
     * {@code params}).
     */
    private List<Ranked> run(BoardQuery query, String selection, int limit, Map<String, Object> params,
            boolean withViewer, String extraLiftCondition) {
        String where = liftConditions(query, params) + extraLiftCondition + " AND " + VISIBLE
                + (query.filtersByBracket() ? " AND (NOT u.hide_body_stats OR u.id = CAST(:viewer AS uuid))" : "");
        params.put("viewer", query.viewerId());
        String best = query.board().isTotal() ? totalBest(where) : singleBest(where);
        String page = "SELECT *, FALSE AS viewer_row FROM ranked WHERE " + selection + " ORDER BY rank LIMIT :limit";
        String sql = "WITH " + best
                + ", ranked AS ("
                + " SELECT b.*, u.username, u.display_name, u.avatar_key, u.hide_body_stats,"
                + " row_number() OVER (ORDER BY b.score DESC, b.tie_reps DESC, b.achieved_at, b.user_id) AS rank"
                + " FROM best b JOIN users u ON u.id = b.user_id) "
                + (withViewer
                        ? "(" + page + ") UNION ALL"
                                + " SELECT *, TRUE AS viewer_row FROM ranked WHERE user_id = CAST(:viewer AS uuid)"
                        : page);
        params.put("limit", limit);
        RowMapper<BoardEntry> entries = mapper(query.viewerId());
        return jdbc.sql(sql).params(params)
                .query((rs, row) -> new Ranked(entries.mapRow(rs, row), rs.getBoolean("viewer_row")))
                .list();
    }

    /** A row of the board query, and whether it is the viewer's extra row. */
    private record Ranked(BoardEntry entry, boolean viewerRow) {
    }

    /** Each lifter's single best matching lift: the heaviest, then the most reps. */
    private static String singleBest(String where) {
        return "best AS ("
                + " SELECT DISTINCT ON (l.user_id)"
                + " l.user_id, l.id AS lift_id, l.weight_kg AS score, l.reps AS tie_reps, l.weight_kg, l.reps, l.e1rm_kg,"
                + " l.age_at_lift, l.bodyweight_kg_at_lift, l.division_at_lift, l.performed_at AS achieved_at,"
                + " NULL::numeric AS squat, NULL::numeric AS bench, NULL::numeric AS deadlift"
                + " FROM lifts l JOIN users u ON u.id = l.user_id"
                + " WHERE " + where
                + " ORDER BY l.user_id, l.weight_kg DESC, l.reps DESC, l.performed_at, l.id)";
    }

    /**
     * Each lifter's heaviest squat, bench and deadlift that match the filters, summed; only lifters with
     * all three. The bracket shown is the one of the most recent of the three.
     */
    private static String totalBest(String where) {
        return "per_lift AS ("
                + " SELECT DISTINCT ON (l.user_id, l.lift_type)"
                + " l.user_id, l.lift_type, l.weight_kg, l.performed_at,"
                + " l.age_at_lift, l.bodyweight_kg_at_lift, l.division_at_lift"
                + " FROM lifts l JOIN users u ON u.id = l.user_id"
                + " WHERE " + where
                + " ORDER BY l.user_id, l.lift_type, l.weight_kg DESC, l.reps DESC, l.performed_at, l.id"
                + "), best AS ("
                + " SELECT user_id, NULL::uuid AS lift_id, sum(weight_kg) AS score, 0 AS tie_reps,"
                + " NULL::numeric AS weight_kg, NULL::smallint AS reps, NULL::numeric AS e1rm_kg,"
                + " (array_agg(age_at_lift ORDER BY performed_at DESC))[1] AS age_at_lift,"
                + " (array_agg(bodyweight_kg_at_lift ORDER BY performed_at DESC))[1] AS bodyweight_kg_at_lift,"
                + " (array_agg(division_at_lift ORDER BY performed_at DESC))[1] AS division_at_lift,"
                + " max(performed_at) AS achieved_at,"
                + " max(weight_kg) FILTER (WHERE lift_type = 'SQUAT') AS squat,"
                + " max(weight_kg) FILTER (WHERE lift_type = 'BENCH') AS bench,"
                + " max(weight_kg) FILTER (WHERE lift_type = 'DEADLIFT') AS deadlift"
                + " FROM per_lift GROUP BY user_id HAVING count(*) = 3)";
    }

    /** The conditions on {@code lifts l} for a board; adds their values to {@code params}. */
    private static String liftConditions(BoardQuery query, Map<String, Object> params) {
        StringBuilder sql = new StringBuilder("l.gym_id = :gym AND l.verification_status = :tier");
        params.put("gym", query.gymId());
        params.put("tier", query.tier().name());
        if (query.board().isTotal()) {
            sql.append(" AND l.lift_type IN ('SQUAT', 'BENCH', 'DEADLIFT')");
        } else {
            sql.append(" AND l.lift_type = :lift");
            params.put("lift", query.board().lifts().getFirst().name());
        }
        if (query.onlyDivision() != null) {
            sql.append(" AND l.division_at_lift = :division");
            params.put("division", query.onlyDivision().name());
        }
        if (query.ageGroup() != null) {
            sql.append(" AND l.age_at_lift BETWEEN :ageMin AND :ageMax");
            params.put("ageMin", query.ageGroup().minAge());
            params.put("ageMax", query.ageGroup().maxAge());
        }
        WeightClass weightClass = query.weightClass();
        if (weightClass != null && weightClass.aboveKg() != null) {
            sql.append(" AND l.bodyweight_kg_at_lift > :bwAbove");
            params.put("bwAbove", weightClass.aboveKg());
        }
        if (weightClass != null && weightClass.upToKg() != null) {
            sql.append(" AND l.bodyweight_kg_at_lift <= :bwUpTo");
            params.put("bwUpTo", weightClass.upToKg());
        }
        if (query.since() != null) {
            sql.append(" AND l.performed_at >= :since");
            params.put("since", utc(query.since()));
        }
        if (query.singlesOnly()) {
            sql.append(" AND l.reps = 1");
        }
        return sql.toString();
    }

    private static RowMapper<BoardEntry> mapper(UUID viewerId) {
        return (rs, row) -> {
            UUID userId = rs.getObject("user_id", UUID.class);
            Division division = Division.valueOf(rs.getString("division_at_lift"));
            // Turn the private snapshot into brackets here, so raw values never leave this class.
            boolean showBrackets = !rs.getBoolean("hide_body_stats") || userId.equals(viewerId);
            AgeGroup ageGroup = showBrackets ? Brackets.ageGroup(rs.getInt("age_at_lift")) : null;
            WeightClass weightClass = showBrackets
                    ? Brackets.weightClass(division, rs.getBigDecimal("bodyweight_kg_at_lift")) : null;
            BigDecimal squat = rs.getBigDecimal("squat");
            TotalParts parts = squat == null ? null
                    : new TotalParts(squat, rs.getBigDecimal("bench"), rs.getBigDecimal("deadlift"));
            int reps = rs.getInt("reps");
            Integer repsOrNull = rs.wasNull() ? null : reps;
            return new BoardEntry(rs.getLong("rank"), userId, rs.getString("username"), rs.getString("display_name"),
                    rs.getString("avatar_key"), rs.getBigDecimal("score"), rs.getBigDecimal("weight_kg"), repsOrNull,
                    rs.getBigDecimal("e1rm_kg"),
                    parts, ageGroup, weightClass, division, instant(rs, "achieved_at"),
                    rs.getObject("lift_id", UUID.class));
        };
    }

    private static Map<String, Object> sliceParams(LiftChanged change) {
        return Map.of("gym", change.gymId(), "lift", change.liftType().name(), "user", change.userId(),
                "tier", change.verificationStatus().name());
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        return rs.getObject(column, OffsetDateTime.class).toInstant();
    }

    private static OffsetDateTime utc(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
