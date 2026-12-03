package com.liftboard.integration;

import com.liftboard.leaderboard.domain.AgeGroup;
import com.liftboard.leaderboard.domain.BoardQuery;
import com.liftboard.leaderboard.domain.BoardType;
import com.liftboard.leaderboard.domain.Brackets;
import com.liftboard.leaderboard.domain.TimeRange;
import com.liftboard.leaderboard.domain.WeightClass;
import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.domain.VerificationStatus;
import com.liftboard.users.domain.Division;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * A deliberately naive ranking, written in Java straight from the rules in docs/PLAN.md section
 * 5.3, to check the SQL store against: load every lift of a gym, filter, keep each lifter's best,
 * sort, number. It shares no code with {@code SqlLeaderboardStore}.
 *
 * <p>Ordering matches PostgreSQL: UUIDs compare as their lowercase text (byte order), not as Java's
 * signed {@code UUID.compareTo}.
 */
final class ReferenceLeaderboard {

    private static final Comparator<UUID> PG_UUID = Comparator.comparing(UUID::toString);

    private ReferenceLeaderboard() {
    }

    /** One lift with its lifter's visibility settings. */
    record Row(UUID liftId, UUID userId, LiftType type, BigDecimal weightKg, int reps, BigDecimal e1rmKg,
            BigDecimal bodyweightKg, int age, Division division, VerificationStatus tier, Instant performedAt,
            boolean show, boolean deleted, boolean hide) {
    }

    /** What a board row must be. {@code reps} is 0 on the total board, where reps do not break ties. */
    record Expected(long rank, UUID userId, BigDecimal scoreKg, int reps, Instant achievedAt, UUID liftId) {
    }

    /** Loads every lift of a gym. */
    static List<Row> load(JdbcClient jdbc, UUID gymId) {
        return jdbc.sql("""
                SELECT l.id, l.user_id, l.lift_type, l.weight_kg, l.reps, l.e1rm_kg, l.bodyweight_kg_at_lift,
                       l.age_at_lift, l.division_at_lift, l.verification_status, l.performed_at,
                       u.show_on_leaderboards, u.deleted_at IS NOT NULL AS deleted, u.hide_body_stats
                FROM lifts l JOIN users u ON u.id = l.user_id
                WHERE l.gym_id = :gym
                """)
                .param("gym", gymId)
                .query((rs, n) -> new Row(rs.getObject("id", UUID.class), rs.getObject("user_id", UUID.class),
                        LiftType.valueOf(rs.getString("lift_type")), rs.getBigDecimal("weight_kg"), rs.getInt("reps"),
                        rs.getBigDecimal("e1rm_kg"), rs.getBigDecimal("bodyweight_kg_at_lift"), rs.getInt("age_at_lift"),
                        Division.valueOf(rs.getString("division_at_lift")),
                        VerificationStatus.valueOf(rs.getString("verification_status")),
                        rs.getObject("performed_at", OffsetDateTime.class).toInstant(),
                        rs.getBoolean("show_on_leaderboards"), rs.getBoolean("deleted"), rs.getBoolean("hide_body_stats")))
                .list();
    }

    /** Ranks a board from the loaded lifts. */
    static List<Expected> rank(List<Row> rows, BoardQuery q) {
        List<Row> matching = rows.stream().filter(r -> matches(r, q)).toList();
        // Boards rank by the weight lifted, then reps, then the earlier lift (docs/adr/0020).
        Comparator<Row> bestFirst = Comparator.comparing(Row::weightKg).reversed()
                .thenComparing(Comparator.comparingInt(Row::reps).reversed())
                .thenComparing(Row::performedAt).thenComparing(Row::liftId, PG_UUID);
        List<Expected> unranked = new ArrayList<>();
        if (!q.board().isTotal()) {
            Map<UUID, Row> best = new HashMap<>();
            for (Row r : matching) {
                best.merge(r.userId(), r, (a, b) -> bestFirst.compare(a, b) <= 0 ? a : b);
            }
            best.values().forEach(r -> unranked.add(new Expected(0, r.userId(), r.weightKg(), r.reps(), r.performedAt(),
                    r.liftId())));
        } else {
            Map<UUID, Map<LiftType, Row>> perUser = new HashMap<>();
            for (Row r : matching) {
                perUser.computeIfAbsent(r.userId(), u -> new EnumMap<>(LiftType.class))
                        .merge(r.type(), r, (a, b) -> bestFirst.compare(a, b) <= 0 ? a : b);
            }
            perUser.forEach((user, lifts) -> {
                if (lifts.size() == 3) {
                    BigDecimal sum = lifts.values().stream().map(Row::weightKg).reduce(BigDecimal.ZERO, BigDecimal::add);
                    Instant last = lifts.values().stream().map(Row::performedAt).max(Comparator.naturalOrder()).orElseThrow();
                    unranked.add(new Expected(0, user, sum, 0, last, null));
                }
            });
        }
        unranked.sort(Comparator.comparing(Expected::scoreKg).reversed()
                .thenComparing(Comparator.comparingInt(Expected::reps).reversed())
                .thenComparing(Expected::achievedAt).thenComparing(Expected::userId, PG_UUID));
        List<Expected> ranked = new ArrayList<>();
        for (int i = 0; i < unranked.size(); i++) {
            Expected e = unranked.get(i);
            ranked.add(new Expected(i + 1, e.userId(), e.scoreKg(), e.reps(), e.achievedAt(), e.liftId()));
        }
        return ranked;
    }

    /** A random filter combination for a board. */
    static BoardQuery randomQuery(Random random, UUID gym, BoardType board, VerificationStatus tier, UUID viewer,
            Instant now) {
        Division division = random.nextInt(3) == 0 ? null : Division.values()[random.nextInt(3)];
        AgeGroup ageGroup = random.nextInt(3) == 0 ? AgeGroup.values()[random.nextInt(AgeGroup.values().length)] : null;
        WeightClass weightClass = null;
        if (division != null && random.nextInt(3) == 0) {
            List<WeightClass> classes = Brackets.weightClasses(division);
            weightClass = classes.get(random.nextInt(classes.size()));
        }
        Instant since = TimeRange.values()[random.nextInt(3)].since(now).orElse(null);
        return new BoardQuery(gym, board, tier, division, ageGroup, weightClass, since, random.nextInt(4) == 0, viewer);
    }

    private static boolean matches(Row r, BoardQuery q) {
        if (r.tier() != q.tier() || !q.board().lifts().contains(r.type()) || !r.show() || r.deleted()) {
            return false;
        }
        // The open division includes everyone.
        if (q.division() != null && q.division() != Division.OPEN && r.division() != q.division()) {
            return false;
        }
        if (q.ageGroup() != null && (r.age() < q.ageGroup().minAge() || r.age() > q.ageGroup().maxAge())) {
            return false;
        }
        WeightClass c = q.weightClass();
        if (c != null && ((c.aboveKg() != null && r.bodyweightKg().compareTo(c.aboveKg()) <= 0)
                || (c.upToKg() != null && r.bodyweightKg().compareTo(c.upToKg()) > 0))) {
            return false;
        }
        if (q.since() != null && r.performedAt().isBefore(q.since())) {
            return false;
        }
        if (q.singlesOnly() && r.reps() != 1) {
            return false;
        }
        boolean bracketFiltered = q.ageGroup() != null || q.weightClass() != null;
        return !(bracketFiltered && r.hide() && !r.userId().equals(q.viewerId()));
    }
}
