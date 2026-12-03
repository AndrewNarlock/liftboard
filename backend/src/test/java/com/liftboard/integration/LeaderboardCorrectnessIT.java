package com.liftboard.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.liftboard.integration.ReferenceLeaderboard.Expected;
import com.liftboard.integration.ReferenceLeaderboard.Row;
import com.liftboard.leaderboard.domain.AgeGroup;
import com.liftboard.leaderboard.domain.BoardCursor;
import com.liftboard.leaderboard.domain.BoardEntry;
import com.liftboard.leaderboard.domain.BoardPage;
import com.liftboard.leaderboard.domain.BoardQuery;
import com.liftboard.leaderboard.domain.BoardType;
import com.liftboard.leaderboard.domain.Brackets;
import com.liftboard.leaderboard.domain.HeldRecord;
import com.liftboard.leaderboard.domain.LeaderboardStore;
import com.liftboard.leaderboard.domain.RecordHolder;
import com.liftboard.leaderboard.domain.TimeRange;
import com.liftboard.leaderboard.domain.WeightClass;
import com.liftboard.lifts.domain.LiftChanged;
import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.domain.Strength;
import com.liftboard.lifts.domain.VerificationStatus;
import com.liftboard.users.domain.Division;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The SQL leaderboard against an independent Java ranking on random data with every awkward case
 * mixed in: exact ties on score and time, hidden and deleted lifters, lifters who hide body stats,
 * lifts in another division than the lifter's current one, both tiers, old and new lifts. Every board,
 * many random filter combinations, every page (docs/PLAN.md Phase 3, "done when").
 */
class LeaderboardCorrectnessIT extends IntegrationTest {

    @Autowired
    private LeaderboardStore store;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void theSqlStoreMatchesAReferenceRankingOnRandomData() {
        long seed = System.nanoTime();
        Random random = new Random(seed);
        String context = "seed " + seed;

        List<UUID> gyms = List.of(Fixtures.gym(jdbc, "Correctness A"), Fixtures.gym(jdbc, "Correctness B"),
                Fixtures.gym(jdbc, "Correctness C"));
        List<UUID> users = new ArrayList<>();
        List<Division> divisions = new ArrayList<>();
        for (int i = 0; i < 120; i++) {
            Division division = Division.values()[random.nextInt(3)];
            users.add(Fixtures.user(jdbc, division, random.nextInt(10) != 0, random.nextInt(5) == 0));
            divisions.add(division);
        }
        for (int i = 0; i < 4; i++) {
            jdbc.sql("UPDATE users SET deleted_at = now() WHERE id = :id").param("id", users.get(i)).update();
        }
        insertRandomLifts(random, gyms, users, divisions, 3000);
        refreshEverySlice();

        Instant now = Instant.now();
        int queries = 0;
        for (UUID gym : gyms) {
            List<Row> rows = ReferenceLeaderboard.load(jdbc, gym);
            for (BoardType board : BoardType.values()) {
                for (VerificationStatus tier : VerificationStatus.values()) {
                    for (int i = 0; i < 12; i++) {
                        UUID viewer = users.get(random.nextInt(users.size()));
                        BoardQuery query = i == 0 ? BoardQuery.unfiltered(gym, board, tier, viewer)
                                : ReferenceLeaderboard.randomQuery(random, gym, board, tier, viewer, now);
                        List<Expected> expected = ReferenceLeaderboard.rank(rows, query);
                        assertThat(readAllPages(query, 5 + random.nextInt(30)))
                                .as("%s, %s", context, query).containsExactlyElementsOf(expected);
                        checkSingleRows(query, expected, viewer, context);
                        queries++;
                    }
                }
            }
            checkRecords(gym, rows, users, context);
        }
        assertThat(queries).isEqualTo(3 * BoardType.values().length * 2 * 12);
    }

    private List<Expected> readAllPages(BoardQuery query, int pageSize) {
        List<Expected> all = new ArrayList<>();
        BoardCursor cursor = null;
        do {
            BoardPage page = store.page(query, cursor, pageSize);
            assertThat(page.entries().size()).isLessThanOrEqualTo(pageSize);
            page.entries().forEach(e -> all.add(asExpected(e)));
            cursor = page.next();
        } while (cursor != null);
        return all;
    }

    private void checkSingleRows(BoardQuery query, List<Expected> expected, UUID viewer, String context) {
        Optional<Expected> mine = expected.stream().filter(e -> e.userId().equals(viewer)).findFirst();
        assertThat(store.entryOf(query, viewer).map(LeaderboardCorrectnessIT::asExpected)).as(context).isEqualTo(mine);
        assertThat(Optional.ofNullable(store.page(query, null, 3).viewer()).map(LeaderboardCorrectnessIT::asExpected))
                .as("the viewer row read with the page, %s", context).isEqualTo(mine);
        Optional<Expected> leader = expected.stream().filter(e -> !e.userId().equals(viewer)).findFirst();
        Optional<Expected> actualLeader = store.leaderExcluding(query, viewer).map(LeaderboardCorrectnessIT::asExpected);
        assertThat(actualLeader.map(Expected::userId)).as(context).isEqualTo(leader.map(Expected::userId));
    }

    private void checkRecords(UUID gym, List<Row> rows, List<UUID> users, String context) {
        Set<UUID> holders = new HashSet<>();
        for (VerificationStatus tier : VerificationStatus.values()) {
            List<RecordHolder> actual = store.recordHolders(gym, tier);
            for (LiftType lift : LiftType.values()) {
                List<Expected> board = ReferenceLeaderboard.rank(rows, BoardQuery.unfiltered(gym, BoardType.of(lift), tier, null));
                Optional<RecordHolder> holder = actual.stream().filter(h -> h.liftType() == lift).findFirst();
                if (board.isEmpty()) {
                    assertThat(holder).as(context).isEmpty();
                } else {
                    assertThat(holder).as(context).isPresent();
                    assertThat(holder.get().userId()).as("%s %s %s", context, lift, tier).isEqualTo(board.getFirst().userId());
                    assertThat(holder.get().weightKg()).isEqualByComparingTo(board.getFirst().scoreKg());
                    holders.add(board.getFirst().userId());
                }
            }
        }
        for (UUID user : users) {
            List<HeldRecord> held = store.recordsHeldBy(user).stream().filter(r -> r.gymId().equals(gym)).toList();
            assertThat(held.isEmpty()).as("%s user %s", context, user).isEqualTo(!holders.contains(user));
        }
    }

    private void insertRandomLifts(Random random, List<UUID> gyms, List<UUID> users, List<Division> divisions, int count) {
        // Few distinct times and weights, so exact ties on score and time are common.
        Instant base = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        List<Instant> times = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            times.add(base.minus(random.nextInt(420), ChronoUnit.DAYS).minus(random.nextInt(3600), ChronoUnit.SECONDS));
        }
        List<Object[]> batch = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            int u = random.nextInt(users.size());
            LiftType type = LiftType.values()[random.nextInt(LiftType.values().length)];
            BigDecimal weight = BigDecimal.valueOf(20 + random.nextInt(60) * 5L);
            if (weight.compareTo(type.maxWeightKg()) > 0) {
                weight = type.maxWeightKg();
            }
            int reps = random.nextInt(3) == 0 ? 1 : 1 + random.nextInt(10);
            BigDecimal bodyweight = BigDecimal.valueOf(4500 + random.nextInt(9000), 2);
            if (random.nextInt(10) == 0) {
                bodyweight = new BigDecimal("83.00");
            }
            Division division = random.nextInt(8) == 0 ? Division.values()[random.nextInt(3)] : divisions.get(u);
            VerificationStatus tier = random.nextInt(5) == 0 ? VerificationStatus.VERIFIED : VerificationStatus.UNVERIFIED;
            batch.add(new Object[] {UUID.randomUUID(), users.get(u), gyms.get(random.nextInt(gyms.size())), type.name(),
                    weight, reps, Strength.estimateOneRepMax(weight, reps), bodyweight.setScale(2, RoundingMode.HALF_UP),
                    18 + random.nextInt(55), division.name(), tier.name(),
                    Timestamp.from(times.get(random.nextInt(times.size())))});
        }
        jdbcTemplate.batchUpdate("""
                INSERT INTO lifts (id, user_id, gym_id, lift_type, weight_kg, reps, e1rm_kg, bodyweight_kg_at_lift,
                                   age_at_lift, division_at_lift, verification_status, performed_at, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, now())
                """, batch);
    }

    /** Lifts written straight to the table have no outbox events, so bring records up to date here. */
    private void refreshEverySlice() {
        jdbc.sql("""
                SELECT DISTINCT l.user_id, l.gym_id, l.lift_type, l.verification_status
                FROM lifts l JOIN gyms g ON g.id = l.gym_id WHERE g.name LIKE 'Correctness %'
                  AND NOT EXISTS (SELECT 1 FROM gym_records r WHERE r.gym_id = l.gym_id AND r.user_id = l.user_id
                                  AND r.lift_type = l.lift_type AND r.verification_status = l.verification_status)
                """)
                .query((rs, n) -> new LiftChanged(rs.getObject("user_id", UUID.class), rs.getObject("gym_id", UUID.class),
                        LiftType.valueOf(rs.getString("lift_type")),
                        VerificationStatus.valueOf(rs.getString("verification_status"))))
                .list()
                .forEach(store::refresh);
    }

    private static Expected asExpected(BoardEntry e) {
        return new Expected(e.rank(), e.userId(), e.scoreKg(), e.reps() == null ? 0 : e.reps(), e.achievedAt(), e.liftId());
    }
}
