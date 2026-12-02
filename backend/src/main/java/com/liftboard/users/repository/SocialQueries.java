package com.liftboard.users.repository;

import com.liftboard.common.pagination.KeysetCursor;
import com.liftboard.users.domain.FollowChanged;
import com.liftboard.users.domain.FollowCounts;
import com.liftboard.users.domain.FollowState;
import com.liftboard.users.domain.Person;
import com.liftboard.users.domain.Relationship;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Follows, follow requests, declines and blocks (docs/PLAN.md section 14), in plain SQL: the tables
 * have two-column keys and the counts are recounted with set-based statements, which is simpler
 * here than in JPA. Every value is a bound parameter.
 *
 * <p>Lists leave out deleted accounts and anyone in a block with the viewer.
 */
@Repository
public class SocialQueries {

    private static final String PERSON_COLUMNS = "u.id, u.username, u.display_name, u.avatar_key";
    private static final String NOT_BLOCKED_WITH_VIEWER = """
            NOT EXISTS (SELECT 1 FROM blocks b
                        WHERE (b.blocker_id = :viewer AND b.blocked_id = u.id)
                           OR (b.blocker_id = u.id AND b.blocked_id = :viewer))""";

    private final JdbcClient jdbc;

    /**
     * Creates the queries.
     *
     * @param jdbc the database client
     */
    public SocialQueries(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Reads how a viewer and another person are connected.
     *
     * @param viewer the viewer
     * @param other the other person
     * @return the relationship, seen from the viewer
     */
    public Relationship relationship(UUID viewer, UUID other) {
        return jdbc.sql("""
                SELECT (SELECT status FROM follows WHERE follower_id = :viewer AND followee_id = :other) AS following,
                       (SELECT status FROM follows WHERE follower_id = :other AND followee_id = :viewer) AS followed_by,
                       EXISTS (SELECT 1 FROM blocks WHERE blocker_id = :viewer AND blocked_id = :other) AS blocking,
                       EXISTS (SELECT 1 FROM blocks WHERE blocker_id = :other AND blocked_id = :viewer) AS blocked_by
                """)
                .param("viewer", viewer)
                .param("other", other)
                .query((rs, row) -> new Relationship(state(rs.getString("following")), state(rs.getString("followed_by")),
                        rs.getBoolean("blocking"), rs.getBoolean("blocked_by")))
                .single();
    }

    /**
     * Finds which of some people are in a block with the viewer, in either direction.
     *
     * @param viewer the viewer
     * @param others the people to check
     * @return those blocked by or blocking the viewer
     */
    public Set<UUID> blockedEitherWay(UUID viewer, Collection<UUID> others) {
        if (others.isEmpty()) {
            return Set.of();
        }
        return new HashSet<>(jdbc.sql("""
                SELECT blocked_id FROM blocks WHERE blocker_id = :viewer AND blocked_id IN (:ids)
                UNION
                SELECT blocker_id FROM blocks WHERE blocked_id = :viewer AND blocker_id IN (:ids)
                """)
                .param("viewer", viewer)
                .param("ids", List.copyOf(new HashSet<>(others)))
                .query(UUID.class)
                .list());
    }

    /**
     * Reads a person's stored follow counts.
     *
     * @param userId the person
     * @return the counts, or zero for an unknown id
     */
    public FollowCounts counts(UUID userId) {
        return jdbc.sql("SELECT followers_count, following_count, friends_count FROM users WHERE id = :id")
                .param("id", userId)
                .query((rs, row) -> new FollowCounts(rs.getInt("followers_count"), rs.getInt("following_count"),
                        rs.getInt("friends_count")))
                .optional()
                .orElse(FollowCounts.ZERO);
    }

    /**
     * Adds a follow or a request, unless one exists already.
     *
     * @param follower who follows
     * @param followee whom
     * @param state {@link FollowState#ACCEPTED} or {@link FollowState#REQUESTED}
     * @param now the current time
     * @return {@code true} if a row was added
     */
    public boolean insertFollow(UUID follower, UUID followee, FollowState state, Instant now) {
        if (state == FollowState.NONE) {
            throw new IllegalArgumentException("state must be ACCEPTED or REQUESTED");
        }
        boolean accepted = state == FollowState.ACCEPTED;
        return jdbc.sql("""
                INSERT INTO follows (follower_id, followee_id, status, created_at, accepted_at)
                VALUES (:follower, :followee, :status, :now, CASE WHEN :accepted THEN CAST(:now AS timestamptz) END)
                ON CONFLICT (follower_id, followee_id) DO NOTHING
                """)
                .param("follower", follower)
                .param("followee", followee)
                .param("status", accepted ? "ACCEPTED" : "PENDING")
                .param("now", utc(now))
                .param("accepted", accepted)
                .update() == 1;
    }

    /**
     * Accepts a pending request.
     *
     * @param follower who asked
     * @param followee who accepts
     * @param now the current time
     * @return {@code true} if there was a pending request
     */
    public boolean acceptRequest(UUID follower, UUID followee, Instant now) {
        return jdbc.sql("""
                UPDATE follows SET status = 'ACCEPTED', accepted_at = :now
                WHERE follower_id = :follower AND followee_id = :followee AND status = 'PENDING'
                """)
                .param("follower", follower)
                .param("followee", followee)
                .param("now", utc(now))
                .update() == 1;
    }

    /**
     * Accepts every pending request to someone, for when they make their profile public.
     *
     * @param followee whose requests
     * @param now the current time
     * @return the people whose requests were accepted
     */
    public List<UUID> acceptAllRequests(UUID followee, Instant now) {
        return jdbc.sql("""
                UPDATE follows SET status = 'ACCEPTED', accepted_at = :now
                WHERE followee_id = :followee AND status = 'PENDING'
                RETURNING follower_id
                """)
                .param("followee", followee)
                .param("now", utc(now))
                .query(UUID.class)
                .list();
    }

    /**
     * Removes a follow or a request.
     *
     * @param follower who follows
     * @param followee whom
     * @param only remove only a follow in this state; {@code null} or {@link FollowState#NONE} for either
     * @return what was removed, or empty if there was nothing
     */
    public Optional<FollowState> deleteFollow(UUID follower, UUID followee, FollowState only) {
        String status = switch (only == null ? FollowState.NONE : only) {
            case NONE -> "";
            case REQUESTED -> " AND status = 'PENDING'";
            case ACCEPTED -> " AND status = 'ACCEPTED'";
        };
        return jdbc.sql("DELETE FROM follows WHERE follower_id = :follower AND followee_id = :followee"
                        + status + " RETURNING status")
                .param("follower", follower)
                .param("followee", followee)
                .query((rs, row) -> state(rs.getString("status")))
                .optional();
    }

    /**
     * Removes every follow and request between two people, in both directions.
     *
     * @param a one person
     * @param b the other
     * @return the accepted follows that were removed
     */
    public List<FollowChanged> deleteFollowsBetween(UUID a, UUID b) {
        return acceptedOf(jdbc.sql("""
                DELETE FROM follows
                WHERE (follower_id = :a AND followee_id = :b) OR (follower_id = :b AND followee_id = :a)
                RETURNING follower_id, followee_id, status
                """)
                .param("a", a)
                .param("b", b));
    }

    /**
     * Records that a request was declined, so it cannot be sent again for a while.
     *
     * @param follower who asked
     * @param followee who declined
     * @param now the current time
     */
    public void recordDecline(UUID follower, UUID followee, Instant now) {
        jdbc.sql("""
                INSERT INTO follow_declines (follower_id, followee_id, declined_at) VALUES (:follower, :followee, :now)
                ON CONFLICT (follower_id, followee_id) DO UPDATE SET declined_at = EXCLUDED.declined_at
                """)
                .param("follower", follower)
                .param("followee", followee)
                .param("now", utc(now))
                .update();
    }

    /**
     * Returns when a request from one person to another was last declined.
     *
     * @param follower who asked
     * @param followee who declined
     * @return the time, or empty if never
     */
    public Optional<Instant> declinedAt(UUID follower, UUID followee) {
        return jdbc.sql("SELECT declined_at FROM follow_declines WHERE follower_id = :follower AND followee_id = :followee")
                .param("follower", follower)
                .param("followee", followee)
                .query((rs, row) -> instant(rs, "declined_at"))
                .optional();
    }

    /**
     * Deletes decline records older than a cut-off; after that the request may be sent again.
     *
     * @param cutoff declines before this time are deleted
     * @return how many were deleted
     */
    public int deleteDeclinesBefore(Instant cutoff) {
        return jdbc.sql("DELETE FROM follow_declines WHERE declined_at < :cutoff").param("cutoff", utc(cutoff)).update();
    }

    /**
     * Adds a block, unless it exists already.
     *
     * @param blocker who blocks
     * @param blocked whom
     * @param now the current time
     * @return {@code true} if it was added
     */
    public boolean insertBlock(UUID blocker, UUID blocked, Instant now) {
        return jdbc.sql("""
                INSERT INTO blocks (blocker_id, blocked_id, created_at) VALUES (:blocker, :blocked, :now)
                ON CONFLICT (blocker_id, blocked_id) DO NOTHING
                """)
                .param("blocker", blocker)
                .param("blocked", blocked)
                .param("now", utc(now))
                .update() == 1;
    }

    /**
     * Removes a block.
     *
     * @param blocker who blocked
     * @param blocked whom
     * @return {@code true} if there was one
     */
    public boolean deleteBlock(UUID blocker, UUID blocked) {
        return jdbc.sql("DELETE FROM blocks WHERE blocker_id = :blocker AND blocked_id = :blocked")
                .param("blocker", blocker)
                .param("blocked", blocked)
                .update() == 1;
    }

    /**
     * Lists someone's accepted followers, newest first.
     *
     * @param userId whose followers
     * @param viewer who is looking; people in a block with them are left out
     * @param after where the previous page ended, or {@code null}
     * @param limit the most rows
     * @return the people
     */
    public List<Person> followers(UUID userId, UUID viewer, KeysetCursor after, int limit) {
        return list("SELECT " + PERSON_COLUMNS + ", f.created_at AS since"
                + " FROM follows f JOIN users u ON u.id = f.follower_id"
                + " WHERE f.followee_id = :user AND f.status = 'ACCEPTED' AND u.deleted_at IS NULL AND u.banned_at IS NULL"
                + " AND " + NOT_BLOCKED_WITH_VIEWER, "f.created_at", "f.follower_id", userId, viewer, after, limit);
    }

    /**
     * Lists the people someone follows, newest first.
     *
     * @param userId whose follows
     * @param viewer who is looking; people in a block with them are left out
     * @param after where the previous page ended, or {@code null}
     * @param limit the most rows
     * @return the people
     */
    public List<Person> following(UUID userId, UUID viewer, KeysetCursor after, int limit) {
        return list("SELECT " + PERSON_COLUMNS + ", f.created_at AS since"
                + " FROM follows f JOIN users u ON u.id = f.followee_id"
                + " WHERE f.follower_id = :user AND f.status = 'ACCEPTED' AND u.deleted_at IS NULL AND u.banned_at IS NULL"
                + " AND " + NOT_BLOCKED_WITH_VIEWER, "f.created_at", "f.followee_id", userId, viewer, after, limit);
    }

    /**
     * Lists someone's friends (people they follow who follow them back), newest follow first.
     *
     * @param userId whose friends
     * @param after where the previous page ended, or {@code null}
     * @param limit the most rows
     * @return the people
     */
    public List<Person> friends(UUID userId, KeysetCursor after, int limit) {
        return list("SELECT " + PERSON_COLUMNS + ", f.created_at AS since"
                + " FROM follows f"
                + " JOIN follows back ON back.follower_id = f.followee_id AND back.followee_id = f.follower_id"
                + " AND back.status = 'ACCEPTED'"
                + " JOIN users u ON u.id = f.followee_id"
                + " WHERE f.follower_id = :user AND f.status = 'ACCEPTED' AND u.deleted_at IS NULL AND u.banned_at IS NULL"
                + " AND " + NOT_BLOCKED_WITH_VIEWER, "f.created_at", "f.followee_id", userId, userId, after, limit);
    }

    /**
     * Lists pending requests to follow someone, newest first.
     *
     * @param userId who was asked
     * @param after where the previous page ended, or {@code null}
     * @param limit the most rows
     * @return the people asking
     */
    public List<Person> requests(UUID userId, KeysetCursor after, int limit) {
        return list("SELECT " + PERSON_COLUMNS + ", f.created_at AS since"
                + " FROM follows f JOIN users u ON u.id = f.follower_id"
                + " WHERE f.followee_id = :user AND f.status = 'PENDING' AND u.deleted_at IS NULL AND u.banned_at IS NULL"
                + " AND " + NOT_BLOCKED_WITH_VIEWER, "f.created_at", "f.follower_id", userId, userId, after, limit);
    }

    /**
     * Counts pending requests to follow someone.
     *
     * @param userId who was asked
     * @return how many are waiting
     */
    public int requestCount(UUID userId) {
        return jdbc.sql("""
                SELECT count(*) FROM follows f JOIN users u ON u.id = f.follower_id
                WHERE f.followee_id = :user AND f.status = 'PENDING' AND u.deleted_at IS NULL AND u.banned_at IS NULL
                """)
                .param("user", userId)
                .query(Integer.class)
                .single();
    }

    /**
     * Lists the people someone blocked, newest first.
     *
     * @param userId who blocked them
     * @param after where the previous page ended, or {@code null}
     * @param limit the most rows
     * @return the people
     */
    public List<Person> blocked(UUID userId, KeysetCursor after, int limit) {
        return list("SELECT " + PERSON_COLUMNS + ", b.created_at AS since"
                + " FROM blocks b JOIN users u ON u.id = b.blocked_id"
                + " WHERE b.blocker_id = :user AND u.deleted_at IS NULL AND u.banned_at IS NULL",
                "b.created_at", "b.blocked_id", userId, userId, after, limit);
    }

    /**
     * Finds people by part of their username or display name: public profiles, plus people the
     * viewer already follows (docs/PLAN.md section 14.4). Exact and prefix matches come first.
     *
     * @param viewer who is searching; left out of the results, as is anyone in a block with them
     * @param text what was typed, at least 2 characters
     * @param limit the most rows
     * @return the matches
     */
    public List<Person> search(UUID viewer, String text, int limit) {
        String lower = text.toLowerCase(Locale.ROOT);
        String escaped = lower.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return jdbc.sql("SELECT " + PERSON_COLUMNS + ", u.created_at AS since FROM users u"
                        + " WHERE u.deleted_at IS NULL AND u.banned_at IS NULL AND u.id <> :viewer"
                        + " AND (lower(u.username) LIKE :contains OR lower(u.display_name) LIKE :contains)"
                        + " AND (u.profile_visibility = 'PUBLIC' OR EXISTS (SELECT 1 FROM follows f"
                        + " WHERE f.follower_id = :viewer AND f.followee_id = u.id AND f.status = 'ACCEPTED'))"
                        + " AND " + NOT_BLOCKED_WITH_VIEWER
                        + " ORDER BY lower(u.username) = :exact DESC, lower(u.username) LIKE :prefix DESC,"
                        + " char_length(u.username), lower(u.username)"
                        + " LIMIT :limit")
                .param("viewer", viewer)
                .param("contains", "%" + escaped + "%")
                .param("prefix", escaped + "%")
                .param("exact", lower)
                .param("limit", limit)
                .query(SocialQueries::person)
                .list();
    }

    /**
     * Recounts one person's follower, following and friend counts from {@code follows}. Takes a
     * lock per person first, so two recounts of the same person never interleave and leave an old
     * count behind.
     *
     * @param userId the person
     */
    public void recount(UUID userId) {
        jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended(:key, 0))")
                .param("key", "follow_counts:" + userId)
                .query()
                .listOfRows();
        jdbc.sql("""
                UPDATE users u SET
                    followers_count = (SELECT count(*) FROM follows f WHERE f.followee_id = u.id AND f.status = 'ACCEPTED'),
                    following_count = (SELECT count(*) FROM follows f WHERE f.follower_id = u.id AND f.status = 'ACCEPTED'),
                    friends_count = (SELECT count(*) FROM follows f
                                     JOIN follows back ON back.follower_id = f.followee_id
                                                      AND back.followee_id = f.follower_id AND back.status = 'ACCEPTED'
                                     WHERE f.follower_id = u.id AND f.status = 'ACCEPTED')
                WHERE u.id = :id
                """)
                .param("id", userId)
                .update();
    }

    /**
     * Recounts everyone whose stored counts differ from {@code follows}: the nightly repair
     * (docs/PLAN.md section 14.3).
     *
     * @return how many people's counts were corrected
     */
    public int recountAll() {
        return jdbc.sql("""
                WITH followers AS (SELECT followee_id AS id, count(*) AS n FROM follows WHERE status = 'ACCEPTED'
                                   GROUP BY followee_id),
                     following AS (SELECT follower_id AS id, count(*) AS n FROM follows WHERE status = 'ACCEPTED'
                                   GROUP BY follower_id),
                     friends AS (SELECT f.follower_id AS id, count(*) AS n FROM follows f
                                 JOIN follows back ON back.follower_id = f.followee_id
                                                  AND back.followee_id = f.follower_id AND back.status = 'ACCEPTED'
                                 WHERE f.status = 'ACCEPTED' GROUP BY f.follower_id),
                     truth AS (SELECT u.id, coalesce(a.n, 0) AS followers, coalesce(b.n, 0) AS following,
                                      coalesce(c.n, 0) AS friends
                               FROM users u
                               LEFT JOIN followers a ON a.id = u.id
                               LEFT JOIN following b ON b.id = u.id
                               LEFT JOIN friends c ON c.id = u.id)
                UPDATE users u
                SET followers_count = t.followers, following_count = t.following, friends_count = t.friends
                FROM truth t
                WHERE u.id = t.id
                  AND (u.followers_count, u.following_count, u.friends_count)
                      IS DISTINCT FROM (t.followers::int, t.following::int, t.friends::int)
                """)
                .update();
    }

    /**
     * Removes every follow, request, decline and block a deleted account took part in.
     *
     * @param userId the deleted account
     * @return the accepted follows that were removed, so the other people's counts can be recounted
     */
    public List<FollowChanged> deleteAllFor(UUID userId) {
        List<FollowChanged> accepted = acceptedOf(jdbc.sql("""
                DELETE FROM follows WHERE follower_id = :user OR followee_id = :user
                RETURNING follower_id, followee_id, status
                """)
                .param("user", userId));
        jdbc.sql("DELETE FROM follow_declines WHERE follower_id = :user OR followee_id = :user")
                .param("user", userId).update();
        jdbc.sql("DELETE FROM blocks WHERE blocker_id = :user OR blocked_id = :user").param("user", userId).update();
        return accepted;
    }

    /** Runs a {@code DELETE ... RETURNING follower_id, followee_id, status} and keeps the accepted rows. */
    private static List<FollowChanged> acceptedOf(JdbcClient.StatementSpec delete) {
        List<FollowChanged> accepted = new ArrayList<>();
        delete.query((RowCallbackHandler) rs -> {
            if ("ACCEPTED".equals(rs.getString("status"))) {
                accepted.add(new FollowChanged(rs.getObject("follower_id", UUID.class),
                        rs.getObject("followee_id", UUID.class)));
            }
        });
        return accepted;
    }

    private List<Person> list(String select, String timeColumn, String idColumn, UUID userId, UUID viewer,
            KeysetCursor after, int limit) {
        String sql = select
                + (after == null ? "" : " AND (" + timeColumn + ", " + idColumn + ") < (:t, :id)")
                + " ORDER BY " + timeColumn + " DESC, " + idColumn + " DESC LIMIT :limit";
        JdbcClient.StatementSpec statement = jdbc.sql(sql)
                .param("user", userId)
                .param("viewer", viewer)
                .param("limit", limit);
        if (after != null) {
            statement = statement.param("t", utc(after.time())).param("id", after.id());
        }
        return statement.query(SocialQueries::person).list();
    }

    private static Person person(ResultSet rs, int row) throws SQLException {
        return new Person(rs.getObject("id", UUID.class), rs.getString("username"), rs.getString("display_name"),
                rs.getString("avatar_key"), instant(rs, "since"));
    }

    private static FollowState state(String status) {
        if (status == null) {
            return FollowState.NONE;
        }
        return "ACCEPTED".equals(status) ? FollowState.ACCEPTED : FollowState.REQUESTED;
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        return rs.getObject(column, OffsetDateTime.class).toInstant();
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant == null ? null : OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
