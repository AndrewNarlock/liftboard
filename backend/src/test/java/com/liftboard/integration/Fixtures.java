package com.liftboard.integration;

import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.domain.Strength;
import com.liftboard.lifts.domain.VerificationStatus;
import com.liftboard.users.domain.Division;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Rows written straight to the database, for tests that need control the API does not give (a lift
 * in the past, a lifter of a given age, a verified lift) or many rows quickly. Every row is unique,
 * so tests sharing the database never see each other's data.
 */
final class Fixtures {

    private Fixtures() {
    }

    /**
     * Adds an open gym at a random spot.
     *
     * @return its id
     */
    static UUID gym(JdbcClient jdbc, String name) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        return gymAt(jdbc, name, -60 + random.nextDouble() * 120, -170 + random.nextDouble() * 340);
    }

    /**
     * Adds an open gym at a position.
     *
     * @return its id
     */
    static UUID gymAt(JdbcClient jdbc, String name, double latitude, double longitude) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO gyms (id, name, latitude, longitude, source, status, created_at, updated_at)
                VALUES (:id, :name, :lat, :lon, 'USER', 'ACTIVE', now(), now())
                """)
                .param("id", id).param("name", name).param("lat", latitude).param("lon", longitude)
                .update();
        return id;
    }

    /** Marks a gym closed. */
    static void closeGym(JdbcClient jdbc, UUID gymId) {
        jdbc.sql("UPDATE gyms SET status = 'CLOSED' WHERE id = :id").param("id", gymId).update();
    }

    /**
     * Adds a user who cannot sign in (no sign-in method), for boards that need many lifters.
     *
     * @return the user id
     */
    static UUID user(JdbcClient jdbc, Division division, boolean showOnLeaderboards, boolean hideBodyStats) {
        UUID id = UUID.randomUUID();
        String handle = "f_" + id.toString().replace("-", "").substring(0, 16);
        jdbc.sql("""
                INSERT INTO users (id, email, username, birth_date, division, show_on_leaderboards, hide_body_stats,
                                   email_verified_at, created_at, updated_at)
                VALUES (:id, :email, :username, :birth, :division, :show, :hide, now(), now(), now())
                """)
                .param("id", id)
                .param("email", handle + "@example.com")
                .param("username", handle)
                .param("birth", LocalDate.now().minusYears(30))
                .param("division", division.name())
                .param("show", showOnLeaderboards)
                .param("hide", hideBodyStats)
                .update();
        return id;
    }

    /** Sets a user's profile visibility ({@code PUBLIC} or {@code FOLLOWERS}). */
    static void visibility(JdbcClient jdbc, UUID userId, String visibility) {
        jdbc.sql("UPDATE users SET profile_visibility = :v WHERE id = :id").param("v", visibility).param("id", userId)
                .update();
    }

    /** Adds an accepted follow (or, with {@code accepted} false, a pending request). Counts are not updated. */
    static void follow(JdbcClient jdbc, UUID follower, UUID followee, boolean accepted) {
        jdbc.sql("""
                INSERT INTO follows (follower_id, followee_id, status, created_at, accepted_at)
                VALUES (:a, :b, :status, now(), CASE WHEN :accepted THEN now() END)
                """)
                .param("a", follower).param("b", followee).param("status", accepted ? "ACCEPTED" : "PENDING")
                .param("accepted", accepted)
                .update();
    }

    /** Adds a block. */
    static void block(JdbcClient jdbc, UUID blocker, UUID blocked) {
        jdbc.sql("INSERT INTO blocks (blocker_id, blocked_id, created_at) VALUES (:a, :b, now())")
                .param("a", blocker).param("b", blocked).update();
    }

    /**
     * Adds a text post at a time: for everyone with a gym, for followers without, as the API does by
     * default for a public profile.
     *
     * @return the post id
     */
    static UUID textPost(JdbcClient jdbc, UUID userId, UUID gymId, String body, Instant createdAt) {
        return textPost(jdbc, userId, gymId, gymId == null ? "FOLLOWERS" : "PUBLIC", body, createdAt);
    }

    /**
     * Adds a text post with an audience ({@code PUBLIC} needs a gym) at a time.
     *
     * @return the post id
     */
    static UUID textPost(JdbcClient jdbc, UUID userId, UUID gymId, String audience, String body, Instant createdAt) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO posts (id, user_id, kind, gym_id, audience, body, created_at)
                VALUES (:id, :user, 'TEXT', :gym, :audience, :body, :at)
                """)
                .param("id", id).param("user", userId).param("gym", gymId).param("audience", audience)
                .param("body", body)
                .param("at", OffsetDateTime.ofInstant(createdAt, ZoneOffset.UTC))
                .update();
        return id;
    }

    /** Adds a like and a comment from a user on a post, without updating counts. */
    static void likeAndComment(JdbcClient jdbc, UUID postId, UUID userId) {
        jdbc.sql("INSERT INTO likes (post_id, user_id, created_at) VALUES (:p, :u, now())")
                .param("p", postId).param("u", userId).update();
        jdbc.sql("INSERT INTO comments (id, post_id, user_id, body, created_at) VALUES (:id, :p, :u, 'nice', now())")
                .param("id", UUID.randomUUID()).param("p", postId).param("u", userId).update();
    }

    /** The username of a user made by {@link #user}. */
    static String username(JdbcClient jdbc, UUID userId) {
        return jdbc.sql("SELECT username FROM users WHERE id = :id").param("id", userId).query(String.class).single();
    }

    /**
     * Adds a lift with full control over its snapshot and time.
     *
     * @return the lift id
     */
    static UUID lift(JdbcClient jdbc, UUID userId, UUID gymId, LiftType type, String weightKg, int reps,
            String bodyweightKg, int age, Division division, VerificationStatus tier, Instant performedAt) {
        UUID id = UUID.randomUUID();
        BigDecimal weight = new BigDecimal(weightKg);
        jdbc.sql("""
                INSERT INTO lifts (id, user_id, gym_id, lift_type, weight_kg, reps, e1rm_kg, bodyweight_kg_at_lift,
                                   age_at_lift, division_at_lift, verification_status, performed_at, created_at)
                VALUES (:id, :user, :gym, :type, :weight, :reps, :e1rm, :bw, :age, :division, :tier, :at, :at)
                """)
                .param("id", id)
                .param("user", userId)
                .param("gym", gymId)
                .param("type", type.name())
                .param("weight", weight)
                .param("reps", reps)
                .param("e1rm", Strength.estimateOneRepMax(weight, reps))
                .param("bw", new BigDecimal(bodyweightKg))
                .param("age", age)
                .param("division", division.name())
                .param("tier", tier.name())
                .param("at", OffsetDateTime.ofInstant(performedAt, ZoneOffset.UTC))
                .update();
        return id;
    }
}
