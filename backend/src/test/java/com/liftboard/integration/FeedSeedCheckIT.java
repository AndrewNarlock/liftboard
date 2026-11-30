package com.liftboard.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.liftboard.common.pagination.KeysetCursor;
import com.liftboard.feed.domain.FeedPost;
import com.liftboard.feed.domain.FeedTab;
import com.liftboard.feed.repository.FeedQueries;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;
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
 * The Phase 4 check on the social seed (tools/seed/seed-social.sql): the Following and Nearby pages
 * match a plain reference query, page after page, and answer well inside the 250 ms target, also for
 * lifters who follow 2,000 people.
 *
 * <p>Tagged {@code seed}, so only {@code ./gradlew seedCheck} runs it, against a seeded database. It
 * fails (rather than skips) when the seed is missing, so a green run always means the check ran.
 */
@Tag("seed")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
class FeedSeedCheckIT {

    private static final Logger log = LoggerFactory.getLogger(FeedSeedCheckIT.class);
    private static final int PAGE = 20;
    private static final int PAGES = 3;
    private static final double RADIUS_M = 25_000;

    @Autowired
    private FeedQueries feed;

    @Autowired
    private JdbcClient jdbc;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        TestDatabase.register(registry);
    }

    @Test
    void feedPagesMatchAReferenceQueryAndStayFast() {
        long seedPosts = jdbc.sql("SELECT count(*) FROM posts p JOIN users u ON u.id = p.user_id"
                + " WHERE u.email LIKE '%@seed.invalid'").query(Long.class).single();
        assertThat(seedPosts).as("run tools/seed/seed.sql and seed-social.sql against this database first")
                .isGreaterThanOrEqualTo(400_000);
        List<UUID> viewers = jdbc.sql("SELECT id FROM users WHERE email LIKE '%@seed.invalid' ORDER BY random() LIMIT 40")
                .query(UUID.class).list();
        List<UUID> heavy = jdbc.sql("SELECT id FROM users WHERE email LIKE '%@seed.invalid' AND following_count >= 1500"
                + " ORDER BY random() LIMIT 10").query(UUID.class).list();
        assertThat(heavy).as("the seed's heavy followers").isNotEmpty();

        List<Double> followingMillis = new ArrayList<>();
        List<Double> nearbyMillis = new ArrayList<>();
        List<UUID> followingViewers = new ArrayList<>(viewers.subList(0, 20));
        followingViewers.addAll(heavy);
        for (UUID viewer : followingViewers) {
            List<UUID> expected = jdbc.sql("""
                    SELECT p.id FROM posts p
                    WHERE p.user_id = :me
                       OR p.user_id IN (SELECT followee_id FROM follows WHERE follower_id = :me AND status = 'ACCEPTED')
                    ORDER BY p.created_at DESC, p.id DESC LIMIT :n
                    """).param("me", viewer).param("n", PAGE * PAGES).query(UUID.class).list();
            assertThat(pages(FeedTab.FOLLOWING, followingMillis,
                    (after, rows) -> feed.following(viewer, false, after, rows))).as("following of " + viewer)
                    .containsExactlyElementsOf(expected);
        }
        for (UUID viewer : viewers.subList(20, 40)) {
            Map<String, Object> point = jdbc.sql("SELECT latitude, longitude FROM gyms WHERE name LIKE 'Seed Gym %'"
                    + " ORDER BY random() LIMIT 1").query().singleRow();
            double lat = ((Number) point.get("latitude")).doubleValue();
            double lon = ((Number) point.get("longitude")).doubleValue();
            List<UUID> expected = jdbc.sql("""
                    SELECT p.id FROM posts p
                    JOIN users u ON u.id = p.user_id
                    JOIN gyms g ON g.id = p.gym_id
                    WHERE g.status = 'ACTIVE'
                      AND ST_DWithin(g.location, ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography, :radius)
                      AND u.deleted_at IS NULL
                      AND (u.id = :me OR u.profile_visibility = 'PUBLIC' OR EXISTS (SELECT 1 FROM follows f
                           WHERE f.follower_id = :me AND f.followee_id = u.id AND f.status = 'ACCEPTED'))
                      AND NOT EXISTS (SELECT 1 FROM blocks b WHERE (b.blocker_id = :me AND b.blocked_id = u.id)
                                                                OR (b.blocker_id = u.id AND b.blocked_id = :me))
                    ORDER BY p.created_at DESC, p.id DESC LIMIT :n
                    """).param("me", viewer).param("lat", lat).param("lon", lon).param("radius", RADIUS_M)
                    .param("n", PAGE * PAGES).query(UUID.class).list();
            assertThat(pages(FeedTab.NEARBY, nearbyMillis,
                    (after, rows) -> feed.nearby(viewer, lat, lon, RADIUS_M, 500, after, rows)))
                    .as("nearby of " + viewer).containsExactlyElementsOf(expected);
        }

        log.info("Following page: p50 {} ms, p95 {} ms, max {} ms ({} pages, {} heavy followers)",
                percentile(followingMillis, 50), percentile(followingMillis, 95), percentile(followingMillis, 100),
                followingMillis.size(), heavy.size());
        log.info("Nearby page: p50 {} ms, p95 {} ms, max {} ms ({} pages)", percentile(nearbyMillis, 50),
                percentile(nearbyMillis, 95), percentile(nearbyMillis, 100), nearbyMillis.size());
        // The database's share of the 250 ms target (docs/PLAN.md section 6.7) should be small.
        assertThat(percentile(followingMillis, 95)).isLessThan(100);
        assertThat(percentile(nearbyMillis, 95)).isLessThan(100);
    }

    /** Reads {@value #PAGES} pages through the cursor, timing each, and returns their post ids in order. */
    private static List<UUID> pages(FeedTab tab, List<Double> millis,
            BiFunction<KeysetCursor, Integer, List<FeedPost>> load) {
        List<UUID> ids = new ArrayList<>();
        KeysetCursor after = null;
        for (int i = 0; i < PAGES; i++) {
            long start = System.nanoTime();
            List<FeedPost> page = load.apply(after, PAGE);
            millis.add((System.nanoTime() - start) / 1_000_000.0);
            page.forEach(p -> ids.add(p.id()));
            if (page.size() < PAGE) {
                break;
            }
            after = new KeysetCursor(tab.cursorKind(), page.getLast().createdAt(), page.getLast().id());
        }
        return ids;
    }

    private static double percentile(List<Double> values, int p) {
        List<Double> sorted = new ArrayList<>(values);
        Collections.sort(sorted);
        int index = (int) Math.ceil(p / 100.0 * sorted.size()) - 1;
        return Math.round(sorted.get(Math.max(0, Math.min(index, sorted.size() - 1))) * 10) / 10.0;
    }
}
