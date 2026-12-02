package com.liftboard.feed.repository;

import com.liftboard.common.pagination.KeysetCursor;
import com.liftboard.feed.domain.CommentRow;
import com.liftboard.feed.domain.FeedPost;
import com.liftboard.feed.domain.FeedPost.RecordDetails;
import com.liftboard.feed.domain.PostAudience;
import com.liftboard.feed.domain.PostKind;
import com.liftboard.feed.domain.Suggestion;
import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.domain.VerificationStatus;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Feed pages, profile posts, comments, likes and follow suggestions, in plain SQL (docs/PLAN.md
 * sections 6.4 and 6.5, docs/adr/0013).
 *
 * <p>Every list is one query: a CTE picks the page's post ids with keyset pagination, then the same
 * statement joins author, gym, lift and the viewer's like. No list ever runs a query per row.
 *
 * <p>The Following and Nearby pages read the newest posts of each followed author (or each nearby
 * gym) through an index probe, then merge them, so a page costs the same however old the cursor is
 * and however many posts the authors have.
 *
 * <p>This class reads {@code users}, {@code follows}, {@code blocks}, {@code gyms} and
 * {@code lifts}, which belong to other features. That is a deliberate, read-only exception recorded
 * in docs/adr/0013, like the leaderboard's in docs/adr/0010: who may see a post must be decided in
 * the same query that pages through posts, or pages would come back short. The visibility rule here
 * mirrors {@code com.liftboard.users.domain.Audience#canSeePost}; FeedIT checks that the two agree.
 */
@Repository
public class FeedQueries {

    /**
     * Who may see a post ({@code p}) by an author ({@code u}): the post is not hidden by moderation,
     * the author is neither deleted nor banned, there is no block either way, and the viewer is the
     * author, an accepted follower, or anyone when the post is for everyone and the profile is public
     * (docs/adr/0014, docs/adr/0015).
     */
    static final String VISIBLE_POST = """
            p.hidden_at IS NULL AND u.deleted_at IS NULL AND u.banned_at IS NULL
            AND (u.id = :viewer OR (p.audience = 'PUBLIC' AND u.profile_visibility = 'PUBLIC')
                 OR EXISTS (SELECT 1 FROM follows vf
                            WHERE vf.follower_id = :viewer AND vf.followee_id = u.id AND vf.status = 'ACCEPTED'))
            AND NOT EXISTS (SELECT 1 FROM blocks vb
                            WHERE (vb.blocker_id = :viewer AND vb.blocked_id = u.id)
                               OR (vb.blocker_id = u.id AND vb.blocked_id = :viewer))""";

    private static final String NOT_BLOCKED_WITH_VIEWER = """
            NOT EXISTS (SELECT 1 FROM blocks vb
                        WHERE (vb.blocker_id = :viewer AND vb.blocked_id = u.id)
                           OR (vb.blocker_id = u.id AND vb.blocked_id = :viewer))""";

    /** Joins a CTE named {@code page} (columns id, created_at) to everything a feed row shows. */
    private static final String DECORATE = """
            SELECT p.id, p.kind, p.user_id, u.username, u.display_name, u.avatar_key, p.body, p.photo_key,
                   p.gym_id, g.name AS gym_name, p.audience, p.lift_id, l.lift_type, l.weight_kg, l.reps, l.e1rm_kg,
                   l.verification_status, p.old_rank, p.new_rank, p.like_count, p.comment_count, p.created_at,
                   (mine.user_id IS NOT NULL) AS liked_by_me
            FROM page
            JOIN posts p ON p.id = page.id
            JOIN users u ON u.id = p.user_id
            LEFT JOIN gyms g ON g.id = p.gym_id
            LEFT JOIN lifts l ON l.id = p.lift_id
            LEFT JOIN likes mine ON mine.post_id = p.id AND mine.user_id = :viewer
            """
            + " WHERE " + VISIBLE_POST
            + " ORDER BY p.created_at DESC, p.id DESC";

    private static final String NEWER_THAN_CURSOR = " AND (p.created_at, p.id) < (:t, :id)";
    /** Posts not hidden by moderation; repeated inside index probes so pages never come back short. */
    private static final String NOT_HIDDEN = " AND p.hidden_at IS NULL";
    private static final String POINT = "ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography";

    private final JdbcClient jdbc;

    /**
     * Creates the queries.
     *
     * @param jdbc the database client
     */
    public FeedQueries(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Reads a page of the Following (or Friends) tab: the viewer's own posts and those of people
     * they follow, newest first.
     *
     * @param viewer the viewer
     * @param friendsOnly only people who also follow the viewer back
     * @param after where the previous page ended, or {@code null}
     * @param limit the most rows
     * @return the posts
     */
    public List<FeedPost> following(UUID viewer, boolean friendsOnly, KeysetCursor after, int limit) {
        String sql = "WITH authors AS ("
                + " SELECT CAST(:viewer AS uuid) AS user_id"
                + " UNION ALL"
                + " SELECT f.followee_id FROM follows f JOIN users fu ON fu.id = f.followee_id"
                + " WHERE f.follower_id = :viewer AND f.status = 'ACCEPTED'"
                + " AND fu.deleted_at IS NULL AND fu.banned_at IS NULL"
                + (friendsOnly ? " AND EXISTS (SELECT 1 FROM follows back WHERE back.follower_id = f.followee_id"
                        + " AND back.followee_id = :viewer AND back.status = 'ACCEPTED')" : "")
                + "), page AS ("
                + " SELECT x.id, x.created_at FROM authors a"
                + " CROSS JOIN LATERAL (SELECT p.id, p.created_at FROM posts p WHERE p.user_id = a.user_id"
                + NOT_HIDDEN
                + (after == null ? "" : NEWER_THAN_CURSOR)
                + " ORDER BY p.created_at DESC, p.id DESC LIMIT :limit) x"
                + " ORDER BY x.created_at DESC, x.id DESC LIMIT :limit) "
                + DECORATE;
        return page(sql, viewer, after, limit).query(FeedQueries::post).list();
    }

    /**
     * Reads a page of the Nearby tab: posts for everyone about gyms within a radius of a point, by
     * authors the viewer may see, newest first. Followers-only posts never show here.
     *
     * @param viewer the viewer
     * @param latitude the point's latitude
     * @param longitude the point's longitude
     * @param radiusMeters how far to look
     * @param maxGyms at most this many of the nearest gyms are read, which bounds the cost
     * @param after where the previous page ended, or {@code null}
     * @param limit the most rows
     * @return the posts
     */
    public List<FeedPost> nearby(UUID viewer, double latitude, double longitude, double radiusMeters, int maxGyms,
            KeysetCursor after, int limit) {
        String sql = "WITH near AS ("
                + " SELECT g.id FROM gyms g"
                + " WHERE g.status = 'ACTIVE' AND ST_DWithin(g.location, " + POINT + ", :radius)"
                + " ORDER BY g.location <-> " + POINT + " LIMIT :maxGyms"
                + "), page AS ("
                + " SELECT x.id, x.created_at FROM near n"
                + " CROSS JOIN LATERAL (SELECT p.id, p.created_at FROM posts p JOIN users u ON u.id = p.user_id"
                + " WHERE p.gym_id = n.id AND p.audience = 'PUBLIC'"
                + (after == null ? "" : NEWER_THAN_CURSOR)
                + " AND " + VISIBLE_POST
                + " ORDER BY p.created_at DESC, p.id DESC LIMIT :limit) x"
                + " ORDER BY x.created_at DESC, x.id DESC LIMIT :limit) "
                + DECORATE;
        return page(sql, viewer, after, limit)
                .param("lat", latitude)
                .param("lon", longitude)
                .param("radius", radiusMeters)
                .param("maxGyms", maxGyms)
                .query(FeedQueries::post)
                .list();
    }

    /**
     * Reads a page of one author's posts, newest first. The caller has already checked that the
     * viewer may see this author's activity.
     *
     * @param viewer the viewer
     * @param authorId the author
     * @param after where the previous page ended, or {@code null}
     * @param limit the most rows
     * @return the posts
     */
    public List<FeedPost> byAuthor(UUID viewer, UUID authorId, KeysetCursor after, int limit) {
        String sql = "WITH page AS (SELECT p.id, p.created_at FROM posts p WHERE p.user_id = :author"
                + NOT_HIDDEN
                + (after == null ? "" : NEWER_THAN_CURSOR)
                + " ORDER BY p.created_at DESC, p.id DESC LIMIT :limit) "
                + DECORATE;
        return page(sql, viewer, after, limit).param("author", authorId).query(FeedQueries::post).list();
    }

    /**
     * Reads one post, if the viewer may see it.
     *
     * @param viewer the viewer
     * @param postId the post
     * @return the post, or empty if it does not exist or the viewer may not see it
     */
    public Optional<FeedPost> post(UUID viewer, UUID postId) {
        return jdbc.sql("WITH page AS (SELECT p.id, p.created_at FROM posts p WHERE p.id = :post) " + DECORATE)
                .param("viewer", viewer)
                .param("post", postId)
                .query(FeedQueries::post)
                .optional();
    }

    /**
     * Returns the author of a post the viewer may see.
     *
     * @param viewer the viewer
     * @param postId the post
     * @return the author, or empty if the post does not exist or the viewer may not see it
     */
    public Optional<UUID> visibleAuthor(UUID viewer, UUID postId) {
        return jdbc.sql("SELECT u.id FROM posts p JOIN users u ON u.id = p.user_id WHERE p.id = :post AND "
                        + VISIBLE_POST)
                .param("viewer", viewer)
                .param("post", postId)
                .query(UUID.class)
                .optional();
    }

    /**
     * Reads a page of a post's comments, oldest first, leaving out comments hidden by moderation and
     * authors who are banned or in a block with the viewer.
     *
     * @param viewer the viewer
     * @param postId the post
     * @param after where the previous page ended, or {@code null}
     * @param limit the most rows
     * @return the comments
     */
    public List<CommentRow> comments(UUID viewer, UUID postId, KeysetCursor after, int limit) {
        String sql = "SELECT c.id, c.post_id, p.user_id AS post_author_id, c.body, c.created_at,"
                + " u.id AS user_id, u.username, u.display_name, u.avatar_key"
                + " FROM comments c JOIN posts p ON p.id = c.post_id JOIN users u ON u.id = c.user_id"
                + " WHERE c.post_id = :post AND c.hidden_at IS NULL AND u.deleted_at IS NULL AND u.banned_at IS NULL"
                + " AND " + NOT_BLOCKED_WITH_VIEWER
                + (after == null ? "" : " AND (c.created_at, c.id) > (:t, :id)")
                + " ORDER BY c.created_at, c.id LIMIT :limit";
        return page(sql, viewer, after, limit).param("post", postId).query(FeedQueries::comment).list();
    }

    /**
     * Reads one comment with its post's author.
     *
     * @param commentId the comment
     * @return the comment, or empty if it does not exist
     */
    public Optional<CommentRow> comment(UUID commentId) {
        return jdbc.sql("""
                SELECT c.id, c.post_id, p.user_id AS post_author_id, c.body, c.created_at,
                       u.id AS user_id, u.username, u.display_name, u.avatar_key
                FROM comments c JOIN posts p ON p.id = c.post_id JOIN users u ON u.id = c.user_id
                WHERE c.id = :id
                """)
                .param("id", commentId)
                .query(FeedQueries::comment)
                .optional();
    }

    /**
     * Returns the author of a comment the viewer may see and report: the comment is not hidden, its
     * author is neither deleted, banned nor in a block with the viewer, and the viewer may see the post.
     *
     * @param viewer the viewer
     * @param commentId the comment
     * @return the comment's author, or empty
     */
    public Optional<UUID> visibleCommentAuthor(UUID viewer, UUID commentId) {
        return jdbc.sql("""
                SELECT c.user_id FROM comments c
                JOIN users cu ON cu.id = c.user_id
                JOIN posts p ON p.id = c.post_id
                JOIN users u ON u.id = p.user_id
                WHERE c.id = :comment AND c.hidden_at IS NULL AND cu.deleted_at IS NULL AND cu.banned_at IS NULL
                  AND NOT EXISTS (SELECT 1 FROM blocks cb
                                  WHERE (cb.blocker_id = :viewer AND cb.blocked_id = cu.id)
                                     OR (cb.blocker_id = cu.id AND cb.blocked_id = :viewer))
                  AND\s""" + VISIBLE_POST)
                .param("viewer", viewer)
                .param("comment", commentId)
                .query(UUID.class)
                .optional();
    }

    /**
     * Counts a user's comments with exactly this text since a time, for the spam check.
     *
     * @param userId the user
     * @param body the cleaned text
     * @param since the start
     * @return the count
     */
    public int countSameComments(UUID userId, String body, Instant since) {
        return jdbc.sql("SELECT count(*) FROM comments WHERE user_id = :user AND created_at > :since AND body = :body")
                .param("user", userId)
                .param("since", utc(since))
                .param("body", body)
                .query(Integer.class)
                .single();
    }

    /**
     * Counts a user's posts with exactly this text since a time, for the spam check.
     *
     * @param userId the user
     * @param body the cleaned text
     * @param since the start
     * @return the count
     */
    public int countSamePosts(UUID userId, String body, Instant since) {
        return jdbc.sql("SELECT count(*) FROM posts WHERE user_id = :user AND created_at > :since AND body = :body")
                .param("user", userId)
                .param("since", utc(since))
                .param("body", body)
                .query(Integer.class)
                .single();
    }

    /**
     * Reads a post for a moderator, hidden or not.
     *
     * @param postId the post
     * @return the post, or empty if it does not exist
     */
    public Optional<ModeratedPostRow> postForModeration(UUID postId) {
        return jdbc.sql("""
                SELECT p.id, p.user_id, u.username, p.kind, p.body, p.photo_key, p.audience, g.name AS gym_name,
                       l.lift_type, l.weight_kg, l.reps, p.created_at, p.hidden_at, p.hidden_reason
                FROM posts p
                JOIN users u ON u.id = p.user_id
                LEFT JOIN gyms g ON g.id = p.gym_id
                LEFT JOIN lifts l ON l.id = p.lift_id
                WHERE p.id = :id
                """)
                .param("id", postId)
                .query((rs, row) -> new ModeratedPostRow(rs.getObject("id", UUID.class),
                        rs.getObject("user_id", UUID.class), rs.getString("username"), rs.getString("kind"),
                        rs.getString("body"), rs.getString("photo_key"), rs.getString("audience"),
                        rs.getString("gym_name"), rs.getString("lift_type"), rs.getBigDecimal("weight_kg"),
                        rs.getObject("reps", Integer.class), instant(rs, "created_at"), nullableInstant(rs, "hidden_at"),
                        rs.getString("hidden_reason")))
                .optional();
    }

    /**
     * Reads a comment for a moderator, hidden or not.
     *
     * @param commentId the comment
     * @return the comment, or empty if it does not exist
     */
    public Optional<ModeratedCommentRow> commentForModeration(UUID commentId) {
        return jdbc.sql("""
                SELECT c.id, c.post_id, c.user_id, u.username, c.body, c.created_at, c.hidden_at, c.hidden_reason
                FROM comments c JOIN users u ON u.id = c.user_id
                WHERE c.id = :id
                """)
                .param("id", commentId)
                .query((rs, row) -> new ModeratedCommentRow(rs.getObject("id", UUID.class),
                        rs.getObject("post_id", UUID.class), rs.getObject("user_id", UUID.class),
                        rs.getString("username"), rs.getString("body"), instant(rs, "created_at"),
                        nullableInstant(rs, "hidden_at"), rs.getString("hidden_reason")))
                .optional();
    }

    /**
     * Hides a post or comment.
     *
     * @param table {@code posts} or {@code comments}
     * @param id the row
     * @param reason {@code REPORTS} (only hides something visible) or {@code MODERATOR} (also turns
     *     an automatic hide into a moderator's decision)
     * @param now the current time
     * @return {@code true} if anything changed
     */
    public boolean hide(ContentTable table, UUID id, String reason, Instant now) {
        String condition = "REPORTS".equals(reason) ? "hidden_at IS NULL" : "hidden_reason IS DISTINCT FROM 'MODERATOR'";
        return jdbc.sql("UPDATE " + table.sql() + " SET hidden_at = coalesce(hidden_at, :now), hidden_reason = :reason"
                        + " WHERE id = :id AND " + condition)
                .param("id", id)
                .param("reason", reason)
                .param("now", utc(now))
                .update() == 1;
    }

    /**
     * Makes a hidden post or comment visible again.
     *
     * @param table {@code posts} or {@code comments}
     * @param id the row
     * @return {@code true} if it was hidden
     */
    public boolean restore(ContentTable table, UUID id) {
        return jdbc.sql("UPDATE " + table.sql() + " SET hidden_at = NULL, hidden_reason = NULL"
                        + " WHERE id = :id AND hidden_at IS NOT NULL")
                .param("id", id)
                .update() == 1;
    }

    /** The tables moderators can hide rows in. Only these fixed names ever reach the SQL. */
    public enum ContentTable {
        /** Posts. */
        POSTS("posts"),
        /** Comments. */
        COMMENTS("comments");

        private final String sql;

        ContentTable(String sql) {
            this.sql = sql;
        }

        String sql() {
            return sql;
        }
    }

    /**
     * A post as a moderator sees it.
     *
     * @param id the post
     * @param authorId the author
     * @param authorUsername the author's username
     * @param kind {@code RECORD} or {@code TEXT}
     * @param body the text, or {@code null}
     * @param photoKey the photo's storage key, or {@code null}
     * @param audience {@code PUBLIC} or {@code FOLLOWERS}
     * @param gymName the gym's name, or {@code null}
     * @param liftType a record post's lift, or {@code null}
     * @param weightKg a record post's weight, or {@code null}
     * @param reps a record post's reps, or {@code null}
     * @param createdAt when it was posted
     * @param hiddenAt when it was hidden, or {@code null}
     * @param hiddenReason {@code REPORTS} or {@code MODERATOR}, or {@code null}
     */
    public record ModeratedPostRow(UUID id, UUID authorId, String authorUsername, String kind, String body,
            String photoKey, String audience, String gymName, String liftType, BigDecimal weightKg,
            Integer reps, Instant createdAt, Instant hiddenAt, String hiddenReason) {
    }

    /**
     * A comment as a moderator sees it.
     *
     * @param id the comment
     * @param postId the post it is on
     * @param authorId the author
     * @param authorUsername the author's username
     * @param body the text
     * @param createdAt when it was written
     * @param hiddenAt when it was hidden, or {@code null}
     * @param hiddenReason {@code REPORTS} or {@code MODERATOR}, or {@code null}
     */
    public record ModeratedCommentRow(UUID id, UUID postId, UUID authorId, String authorUsername, String body,
            Instant createdAt, Instant hiddenAt, String hiddenReason) {
    }

    /**
     * Holds a lock on posting a lift until the transaction ends, so a double tap on "Post it" cannot
     * make two record posts.
     *
     * @param liftId the lift
     */
    public void lockRecordPost(UUID liftId) {
        jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended(:key, 0))")
                .param("key", "record-post:" + liftId)
                .query()
                .listOfRows();
    }

    /**
     * Likes a post, unless the viewer already did.
     *
     * @param postId the post
     * @param userId who likes it
     * @param now the current time
     * @return {@code true} if a like was added
     */
    public boolean like(UUID postId, UUID userId, Instant now) {
        return jdbc.sql("""
                INSERT INTO likes (post_id, user_id, created_at) VALUES (:post, :user, :now)
                ON CONFLICT (post_id, user_id) DO NOTHING
                """)
                .param("post", postId)
                .param("user", userId)
                .param("now", utc(now))
                .update() == 1;
    }

    /**
     * Removes a like.
     *
     * @param postId the post
     * @param userId who liked it
     * @return {@code true} if there was one
     */
    public boolean unlike(UUID postId, UUID userId) {
        return jdbc.sql("DELETE FROM likes WHERE post_id = :post AND user_id = :user")
                .param("post", postId)
                .param("user", userId)
                .update() == 1;
    }

    /**
     * Recounts one post's likes and comments from their tables. Takes a lock per post first, so two
     * recounts never interleave and leave an old count behind.
     *
     * @param postId the post; nothing happens if it was deleted
     */
    public void recountEngagement(UUID postId) {
        jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended(:key, 0))")
                .param("key", "post_counts:" + postId)
                .query()
                .listOfRows();
        jdbc.sql("""
                UPDATE posts p SET
                    like_count = (SELECT count(*) FROM likes WHERE post_id = p.id),
                    comment_count = (SELECT count(*) FROM comments WHERE post_id = p.id AND hidden_at IS NULL)
                WHERE p.id = :id
                """)
                .param("id", postId)
                .update();
    }

    /**
     * Recounts every post whose stored counts differ from its likes and comments: the nightly repair.
     *
     * @return how many posts were corrected
     */
    public int recountAllEngagement() {
        return jdbc.sql("""
                WITH truth AS (
                    SELECT p.id,
                           (SELECT count(*) FROM likes WHERE post_id = p.id)::int AS likes,
                           (SELECT count(*) FROM comments WHERE post_id = p.id AND hidden_at IS NULL)::int AS comments
                    FROM posts p)
                UPDATE posts p SET like_count = t.likes, comment_count = t.comments
                FROM truth t
                WHERE p.id = t.id AND (p.like_count, p.comment_count) IS DISTINCT FROM (t.likes, t.comments)
                """)
                .update();
    }

    /**
     * Suggests lifters to follow: public lifters who appear on boards, have lifted at gyms where the
     * viewer has, and whom the viewer neither follows (or asked to) nor is in a block with. Most lifts
     * at those gyms first (docs/PLAN.md section 14.5).
     *
     * @param viewer the viewer
     * @param limit the most rows
     * @return the suggestions
     */
    public List<Suggestion> suggestions(UUID viewer, int limit) {
        return jdbc.sql("""
                WITH my_gyms AS (SELECT DISTINCT gym_id FROM lifts WHERE user_id = :viewer)
                SELECT u.id, u.username, u.display_name, u.avatar_key, count(*) AS lifts_here
                FROM lifts l
                JOIN my_gyms m ON m.gym_id = l.gym_id
                JOIN users u ON u.id = l.user_id
                WHERE l.user_id <> :viewer AND u.deleted_at IS NULL AND u.banned_at IS NULL
                  AND u.profile_visibility = 'PUBLIC' AND u.show_on_leaderboards
                  AND NOT EXISTS (SELECT 1 FROM follows f WHERE f.follower_id = :viewer AND f.followee_id = u.id)
                """
                + " AND " + NOT_BLOCKED_WITH_VIEWER + """

                GROUP BY u.id, u.username, u.display_name, u.avatar_key
                ORDER BY lifts_here DESC, lower(u.username)
                LIMIT :limit
                """)
                .param("viewer", viewer)
                .param("limit", limit)
                .query((rs, row) -> new Suggestion(rs.getObject("id", UUID.class), rs.getString("username"),
                        rs.getString("display_name"), rs.getString("avatar_key"), rs.getLong("lifts_here")))
                .list();
    }

    /**
     * Deletes every like a deleted account made.
     *
     * @param userId the account
     * @return the posts that lost a like, to recount
     */
    public List<UUID> deleteLikesBy(UUID userId) {
        return jdbc.sql("DELETE FROM likes WHERE user_id = :user RETURNING post_id")
                .param("user", userId).query(UUID.class).list();
    }

    /**
     * Deletes every comment a deleted account wrote.
     *
     * @param userId the account
     * @return the posts that lost a comment, to recount
     */
    public List<UUID> deleteCommentsBy(UUID userId) {
        return jdbc.sql("DELETE FROM comments WHERE user_id = :user RETURNING post_id")
                .param("user", userId).query(UUID.class).list();
    }

    /**
     * Deletes every post of a deleted account; their likes and comments go with them.
     *
     * @param userId the account
     * @return the photo keys of the deleted posts, to delete from storage
     */
    public List<String> deletePostsBy(UUID userId) {
        List<String> photos = new ArrayList<>();
        jdbc.sql("DELETE FROM posts WHERE user_id = :user RETURNING photo_key")
                .param("user", userId)
                .query((RowCallbackHandler) rs -> {
                    String key = rs.getString("photo_key");
                    if (key != null) {
                        photos.add(key);
                    }
                });
        return photos;
    }

    /**
     * Lists everything a user wrote or liked, for the data export.
     *
     * @param userId the user
     * @return posts, comments and likes, newest first
     */
    public ExportRows exportFor(UUID userId) {
        List<ExportRows.ExportedPost> posts = jdbc.sql("""
                SELECT id, kind, audience, body, gym_id, lift_id, photo_key IS NOT NULL AS has_photo, created_at
                FROM posts WHERE user_id = :user ORDER BY created_at DESC
                """)
                .param("user", userId)
                .query((rs, row) -> new ExportRows.ExportedPost(rs.getObject("id", UUID.class), rs.getString("kind"),
                        rs.getString("audience"), rs.getString("body"), rs.getObject("gym_id", UUID.class),
                        rs.getObject("lift_id", UUID.class), rs.getBoolean("has_photo"), instant(rs, "created_at")))
                .list();
        List<ExportRows.ExportedComment> comments = jdbc.sql(
                        "SELECT id, post_id, body, created_at FROM comments WHERE user_id = :user ORDER BY created_at DESC")
                .param("user", userId)
                .query((rs, row) -> new ExportRows.ExportedComment(rs.getObject("id", UUID.class),
                        rs.getObject("post_id", UUID.class), rs.getString("body"), instant(rs, "created_at")))
                .list();
        List<ExportRows.ExportedLike> likes = jdbc.sql(
                        "SELECT post_id, created_at FROM likes WHERE user_id = :user ORDER BY created_at DESC")
                .param("user", userId)
                .query((rs, row) -> new ExportRows.ExportedLike(rs.getObject("post_id", UUID.class),
                        instant(rs, "created_at")))
                .list();
        return new ExportRows(posts, comments, likes);
    }

    /**
     * Everything a user wrote or liked, as the data export lists it.
     *
     * @param posts their posts
     * @param comments their comments
     * @param likes their likes
     */
    public record ExportRows(List<ExportedPost> posts, List<ExportedComment> comments, List<ExportedLike> likes) {

        /**
         * One post.
         *
         * @param id the post
         * @param kind record or text
         * @param audience everyone or followers only
         * @param body the body or caption
         * @param gymId the gym, if any
         * @param liftId the lift of a record post
         * @param hasPhoto whether it has a photo
         * @param createdAt when it was posted
         */
        public record ExportedPost(UUID id, String kind, String audience, String body, UUID gymId, UUID liftId,
                boolean hasPhoto, Instant createdAt) {
        }

        /**
         * One comment.
         *
         * @param id the comment
         * @param postId the post it is on
         * @param body the text
         * @param createdAt when it was written
         */
        public record ExportedComment(UUID id, UUID postId, String body, Instant createdAt) {
        }

        /**
         * One like.
         *
         * @param postId the post
         * @param createdAt when it was liked
         */
        public record ExportedLike(UUID postId, Instant createdAt) {
        }
    }

    private JdbcClient.StatementSpec page(String sql, UUID viewer, KeysetCursor after, int limit) {
        JdbcClient.StatementSpec statement = jdbc.sql(sql).param("viewer", viewer).param("limit", limit);
        if (after != null) {
            statement = statement.param("t", utc(after.time())).param("id", after.id());
        }
        return statement;
    }

    private static FeedPost post(ResultSet rs, int row) throws SQLException {
        PostKind kind = PostKind.valueOf(rs.getString("kind"));
        RecordDetails record = null;
        if (kind == PostKind.RECORD && rs.getString("lift_type") != null) {
            record = new RecordDetails(rs.getObject("lift_id", UUID.class), LiftType.valueOf(rs.getString("lift_type")),
                    rs.getBigDecimal("weight_kg"), rs.getInt("reps"), rs.getBigDecimal("e1rm_kg"),
                    VerificationStatus.valueOf(rs.getString("verification_status")),
                    rs.getObject("old_rank", Integer.class), rs.getObject("new_rank", Integer.class));
        }
        return new FeedPost(rs.getObject("id", UUID.class), kind, rs.getObject("user_id", UUID.class),
                rs.getString("username"), rs.getString("display_name"), rs.getString("avatar_key"),
                rs.getString("body"), rs.getString("photo_key"), rs.getObject("gym_id", UUID.class),
                rs.getString("gym_name"), PostAudience.valueOf(rs.getString("audience")), record,
                rs.getInt("like_count"), rs.getInt("comment_count"), rs.getBoolean("liked_by_me"), instant(rs, "created_at"));
    }

    private static CommentRow comment(ResultSet rs, int row) throws SQLException {
        return new CommentRow(rs.getObject("id", UUID.class), rs.getObject("post_id", UUID.class),
                rs.getObject("post_author_id", UUID.class), rs.getObject("user_id", UUID.class),
                rs.getString("username"), rs.getString("display_name"), rs.getString("avatar_key"),
                rs.getString("body"), instant(rs, "created_at"));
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
