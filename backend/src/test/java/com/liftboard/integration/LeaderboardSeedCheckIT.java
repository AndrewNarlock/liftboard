package com.liftboard.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.liftboard.integration.ReferenceLeaderboard.Expected;
import com.liftboard.integration.ReferenceLeaderboard.Row;
import com.liftboard.leaderboard.domain.BoardCursor;
import com.liftboard.leaderboard.domain.BoardEntry;
import com.liftboard.leaderboard.domain.BoardPage;
import com.liftboard.leaderboard.domain.BoardQuery;
import com.liftboard.leaderboard.domain.BoardType;
import com.liftboard.leaderboard.domain.LeaderboardStore;
import com.liftboard.lifts.domain.VerificationStatus;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * The Phase 3 "done when" check on the 1,000,000-lift seed (tools/seed/seed.sql): the SQL store
 * matches an independent ranking on random seeded gyms, boards, tiers and filters, and its first
 * page answers well inside the 100 ms target.
 *
 * <p>Tagged {@code seed}, so only {@code ./gradlew seedCheck} runs it, against a database that was
 * seeded first. It fails (rather than skips) when the seed is missing, so a green run always means
 * the check really ran.
 */
@Tag("seed")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
class LeaderboardSeedCheckIT {

    private static final Logger log = LoggerFactory.getLogger(LeaderboardSeedCheckIT.class);
    private static final int GYMS_TO_CHECK = 25;

    @Autowired
    private LeaderboardStore store;

    @Autowired
    private JdbcClient jdbc;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        TestDatabase.register(registry);
    }

    @Test
    void theSqlStoreMatchesAReferenceRankingOnTheSeedData() {
        long seedLifts = jdbc.sql("SELECT count(*) FROM lifts l JOIN users u ON u.id = l.user_id"
                + " WHERE u.email LIKE '%@seed.invalid'").query(Long.class).single();
        assertThat(seedLifts).as("run tools/seed/seed.sql against this database first").isGreaterThanOrEqualTo(1_000_000);
        List<UUID> gyms = jdbc.sql("SELECT id FROM gyms WHERE name LIKE 'Seed Gym %' ORDER BY random() LIMIT :n")
                .param("n", GYMS_TO_CHECK).query(UUID.class).list();
        List<UUID> viewers = jdbc.sql("SELECT id FROM users WHERE email LIKE '%@seed.invalid' ORDER BY random() LIMIT 200")
                .query(UUID.class).list();

        long seed = System.nanoTime();
        Random random = new Random(seed);
        Instant now = Instant.now();
        List<Double> firstPageMillis = new ArrayList<>();
        int boards = 0;
        long rowsCompared = 0;
        for (UUID gym : gyms) {
            List<Row> rows = ReferenceLeaderboard.load(jdbc, gym);
            for (BoardType board : BoardType.values()) {
                for (VerificationStatus tier : VerificationStatus.values()) {
                    for (int i = 0; i < 6; i++) {
                        UUID viewer = viewers.get(random.nextInt(viewers.size()));
                        BoardQuery query = i == 0 ? BoardQuery.unfiltered(gym, board, tier, viewer)
                                : ReferenceLeaderboard.randomQuery(random, gym, board, tier, viewer, now);
                        List<Expected> expected = ReferenceLeaderboard.rank(rows, query);

                        long start = System.nanoTime();
                        store.page(query, null, 50);
                        firstPageMillis.add((System.nanoTime() - start) / 1e6);

                        List<Expected> actual = readAllPages(query);
                        assertThat(actual).as("seed %d, %s", seed, query).containsExactlyElementsOf(expected);
                        rowsCompared += actual.size();
                        boards++;
                    }
                }
            }
        }

        Collections.sort(firstPageMillis);
        double p50 = firstPageMillis.get(firstPageMillis.size() / 2);
        double p95 = firstPageMillis.get((int) Math.ceil(firstPageMillis.size() * 0.95) - 1);
        double max = firstPageMillis.getLast();
        log.info("Seed check: {} lifts in the seed; {} boards on {} gyms matched the reference ({} rows); "
                + "first page p50 {} ms, p95 {} ms, max {} ms", seedLifts, boards, gyms.size(), rowsCompared,
                String.format("%.1f", p50), String.format("%.1f", p95), String.format("%.1f", max));
        assertThat(p95).as("first-page p95 in ms (target 100 ms at the API)").isLessThan(100.0);
    }

    private List<Expected> readAllPages(BoardQuery query) {
        List<Expected> all = new ArrayList<>();
        BoardCursor cursor = null;
        do {
            BoardPage page = store.page(query, cursor, 100);
            for (BoardEntry e : page.entries()) {
                all.add(new Expected(e.rank(), e.userId(), e.scoreKg(), e.reps() == null ? 0 : e.reps(), e.achievedAt(),
                        e.liftId()));
            }
            cursor = page.next();
        } while (cursor != null);
        return all;
    }
}
