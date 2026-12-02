package com.liftboard.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.liftboard.integration.TestBeans.QueryCounter;
import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.domain.VerificationStatus;
import com.liftboard.users.domain.Division;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The N+1 guard (docs/PLAN.md section 6.5): every list endpoint runs a fixed number of SQL
 * statements, the same for one row as for a full page. Each list here has 20 or more rows, each
 * with an author, a gym, likes and comments, so a query per row would show at once.
 */
class QueryCountIT extends SocialTestSupport {

    /** Generous upper bound: auth, access checks and the list itself. */
    private static final int MOST_STATEMENTS = 6;

    @Autowired
    private QueryCounter counter;

    private TestAccount viewer;
    private UUID gym;
    private double lat;
    private double lon;
    private UUID busyPost;
    private String author;

    @BeforeEach
    void setUp() throws Exception {
        viewer = signUp();
        lat = -50 + Math.random() * 100;
        lon = -170 + Math.random() * 340;
        gym = Fixtures.gymAt(jdbc, "Query IT " + UUID.randomUUID(), lat, lon);
        UUID authorId = fixtureUser(true);
        author = Fixtures.username(jdbc, authorId);
        Fixtures.follow(jdbc, viewer.id(), authorId, true);
        Fixtures.follow(jdbc, authorId, viewer.id(), true);
        Instant base = Instant.now().minus(1, ChronoUnit.HOURS);
        for (int i = 0; i < 22; i++) {
            UUID other = fixtureUser(true);
            Fixtures.follow(jdbc, viewer.id(), other, true);
            Fixtures.follow(jdbc, other, viewer.id(), true);
            Fixtures.follow(jdbc, other, authorId, true);
            UUID post = Fixtures.textPost(jdbc, other, gym, "post " + i, base.plusSeconds(i));
            Fixtures.likeAndComment(jdbc, post, viewer.id());
            Fixtures.textPost(jdbc, authorId, gym, "author " + i, base.plusSeconds(i));
            Fixtures.lift(jdbc, other, gym, LiftType.SQUAT, String.valueOf(100 + i), 1, "80", 30, Division.OPEN,
                    VerificationStatus.UNVERIFIED, base);
        }
        busyPost = Fixtures.textPost(jdbc, authorId, gym, "busy", base);
        for (int i = 0; i < 22; i++) {
            Fixtures.likeAndComment(jdbc, busyPost, fixtureUser(true));
        }
        logLift(viewer, gym, "SQUAT", "90", 1);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"/api/v1/feed?tab=FOLLOWING", "/api/v1/feed?tab=FRIENDS", "/api/v1/feed?tab=NEARBY&@here",
        "/api/v1/feed?tab=NEARBY", "/api/v1/users/@author/posts?x=1", "/api/v1/posts/@post/comments?x=1",
        "/api/v1/users/@author/followers?x=1", "/api/v1/users/@viewer/following?x=1", "/api/v1/users/me/friends?x=1"})
    void aListRunsTheSameFewStatementsForOneRowAsForAPage(String template) throws Exception {
        String path = template.replace("@here", "latitude=" + lat + "&longitude=" + lon).replace("@author", author)
                .replace("@post", busyPost.toString()).replace("@viewer", viewer.username());

        int one = statements(path + "&limit=1");
        int page = statements(path + "&limit=20");

        assertThat(page).as(path).isEqualTo(one).isLessThanOrEqualTo(MOST_STATEMENTS);
    }

    @Test
    void boardsCheckBlocksWithOneQueryPerPage() throws Exception {
        String board = "/api/v1/gyms/" + gym + "/leaderboard?board=SQUAT";

        int one = statements(board + "&limit=1");
        int page = statements(board + "&limit=20");

        assertThat(page).isEqualTo(one).isLessThanOrEqualTo(MOST_STATEMENTS);
    }

    @Test
    void searchAndSuggestionsAreOneQueryEach() throws Exception {
        for (int i = 0; i < 3; i++) {
            // Lifters at the viewer's gym whom the viewer does not follow yet.
            Fixtures.lift(jdbc, fixtureUser(true), gym, LiftType.BENCH, "80", 1, "80", 30, Division.OPEN,
                    VerificationStatus.UNVERIFIED, Instant.now().minus(1, ChronoUnit.DAYS));
        }
        assertThat(statements("/api/v1/users/search?q=f_")).isLessThanOrEqualTo(MOST_STATEMENTS);
        assertThat(statements("/api/v1/users/suggestions")).isLessThanOrEqualTo(MOST_STATEMENTS);
        assertThat(read(viewer, "/api/v1/users/suggestions").get("suggestions").size()).isPositive();
    }

    @Test
    void theNotificationInboxIsOneQueryPerPage() throws Exception {
        for (int i = 0; i < 22; i++) {
            jdbc.sql("""
                    INSERT INTO notifications (id, recipient_id, type, actor_id, post_id, created_at)
                    VALUES (:id, :recipient, 'LIKE', :actor, :post, now() - make_interval(secs => :i))
                    """)
                    .param("id", UUID.randomUUID()).param("recipient", viewer.id()).param("actor", fixtureUser(true))
                    .param("post", busyPost).param("i", i)
                    .update();
        }
        int one = statements("/api/v1/notifications?limit=1");
        int page = statements("/api/v1/notifications?limit=20");
        assertThat(page).isEqualTo(one).isLessThanOrEqualTo(MOST_STATEMENTS);
    }

    private int statements(String path) throws Exception {
        read(viewer, path); // warm up, so one-off work (caches, first use) is not counted
        counter.start();
        read(viewer, path);
        return counter.stop();
    }
}
