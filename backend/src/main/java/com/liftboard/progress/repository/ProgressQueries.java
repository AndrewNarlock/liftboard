package com.liftboard.progress.repository;

import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.domain.VerificationStatus;
import com.liftboard.progress.domain.Achievement;
import com.liftboard.progress.domain.FirstPlace;
import com.liftboard.progress.domain.LiftRecord;
import com.liftboard.progress.domain.ProgressFacts;
import com.liftboard.progress.domain.XpEntry;
import com.liftboard.progress.domain.XpSource;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Levels, the XP ledger, achievements, the showcase and first places, in plain SQL
 * (docs/adr/0021).
 *
 * <p>Reading a lifter's lifts, follows, posts and likes touches tables of other features: a
 * deliberate, read-only exception like the feed's (docs/adr/0013), so a check needs one query per
 * kind of fact. Nothing here writes to another feature's tables.
 */
@Repository
public class ProgressQueries {

    private final JdbcClient jdbc;

    /**
     * Creates the queries.
     *
     * @param jdbc the database client; it joins the caller's transaction
     */
    public ProgressQueries(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * A lifter's progress row.
     *
     * @param totalXp the XP total
     * @param level the level
     * @param levelSeen the level the app last celebrated
     * @param timeZone the lifter's IANA time zone
     * @param rulesVersion the rules version that last re-checked them
     */
    public record ProgressRow(long totalXp, int level, int levelSeen, String timeZone, int rulesVersion) {
    }

    /**
     * An earned achievement.
     *
     * @param achievement which one
     * @param earnedAt when
     * @param liftId the lift that unlocked it, or {@code null}
     * @param verified whether a verified lift reached it
     * @param seenAt when the app showed it, or {@code null}
     */
    public record EarnedRow(Achievement achievement, Instant earnedAt, UUID liftId, boolean verified, Instant seenAt) {
    }

    /**
     * A first place and since when it has been held.
     *
     * @param place the first place
     * @param since when this lifter's run at the top started
     */
    public record FirstPlaceRow(FirstPlace place, Instant since) {
    }

    /**
     * Returns whether an account is live: not deleted. Banned accounts still count, so their
     * progress is kept for when a ban is lifted.
     *
     * @param userId the account
     * @return {@code true} if it exists and is not deleted
     */
    public boolean isLive(UUID userId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM users WHERE id = :u AND deleted_at IS NULL)")
                .param("u", userId)
                .query(Boolean.class)
                .single();
    }

    /**
     * Returns when an account signed up.
     *
     * @param userId the account
     * @return the time, or empty if there is no such account
     */
    public Optional<Instant> signedUpAt(UUID userId) {
        return jdbc.sql("SELECT created_at FROM users WHERE id = :u")
                .param("u", userId)
                .query((rs, row) -> instant(rs, "created_at"))
                .optional();
    }

    /**
     * Creates a lifter's progress row if it is missing. A new row starts at the current rules
     * version, because the events that follow check it with those rules.
     *
     * @param userId the lifter
     * @param rulesVersion the current rules version
     * @param now the current time
     */
    public void ensureRow(UUID userId, int rulesVersion, Instant now) {
        jdbc.sql("""
                INSERT INTO user_progress (user_id, rules_version, updated_at) VALUES (:u, :version, :now)
                ON CONFLICT (user_id) DO NOTHING
                """)
                .param("u", userId)
                .param("version", rulesVersion)
                .param("now", utc(now))
                .update();
    }

    /**
     * Reads and locks a lifter's progress row until the transaction ends, so two events for the same
     * person run one after the other.
     *
     * @param userId the lifter
     * @return the row, or empty if there is none
     */
    public Optional<ProgressRow> lock(UUID userId) {
        return jdbc.sql("""
                SELECT total_xp, level, level_seen, time_zone, rules_version
                FROM user_progress WHERE user_id = :u FOR UPDATE
                """)
                .param("u", userId)
                .query(ProgressQueries::progressRow)
                .optional();
    }

    /**
     * Reads a lifter's progress row.
     *
     * @param userId the lifter
     * @return the row, or empty if nothing has counted yet
     */
    public Optional<ProgressRow> find(UUID userId) {
        return jdbc.sql("""
                SELECT total_xp, level, level_seen, time_zone, rules_version
                FROM user_progress WHERE user_id = :u
                """)
                .param("u", userId)
                .query(ProgressQueries::progressRow)
                .optional();
    }

    /**
     * Saves a lifter's total and level.
     *
     * @param userId the lifter
     * @param totalXp the total
     * @param level the level
     * @param levelSeen the level the app last celebrated
     * @param rulesVersion the rules version, or {@code null} to leave it
     * @param now the current time
     */
    public void saveTotals(UUID userId, long totalXp, int level, int levelSeen, Integer rulesVersion, Instant now) {
        jdbc.sql("""
                UPDATE user_progress
                SET total_xp = :total, level = :level, level_seen = :seen,
                    rules_version = COALESCE(:version, rules_version), updated_at = :now
                WHERE user_id = :u
                """)
                .param("u", userId)
                .param("total", totalXp)
                .param("level", level)
                .param("seen", levelSeen)
                .param("version", rulesVersion)
                .param("now", utc(now))
                .update();
    }

    /**
     * Saves a lifter's time zone, creating their row if needed.
     *
     * @param userId the lifter
     * @param timeZone an IANA zone the caller has checked
     * @param now the current time
     */
    public void saveTimeZone(UUID userId, String timeZone, Instant now) {
        jdbc.sql("""
                INSERT INTO user_progress (user_id, time_zone, updated_at) VALUES (:u, :tz, :now)
                ON CONFLICT (user_id) DO UPDATE SET time_zone = EXCLUDED.time_zone, updated_at = EXCLUDED.updated_at
                """)
                .param("u", userId)
                .param("tz", timeZone)
                .param("now", utc(now))
                .update();
    }

    /**
     * Marks every unlock and level-up as shown.
     *
     * @param userId the lifter
     * @param now the current time
     */
    public void markSeen(UUID userId, Instant now) {
        jdbc.sql("UPDATE user_achievements SET seen_at = :now WHERE user_id = :u AND seen_at IS NULL")
                .param("u", userId)
                .param("now", utc(now))
                .update();
        jdbc.sql("UPDATE user_progress SET level_seen = level WHERE user_id = :u")
                .param("u", userId)
                .update();
    }

    /**
     * Reads a lifter's lifts.
     *
     * @param userId the lifter
     * @return every lift, in no particular order
     */
    public List<LiftRecord> lifts(UUID userId) {
        return jdbc.sql("""
                SELECT id, gym_id, lift_type, verification_status, weight_kg, reps, performed_at, created_at
                FROM lifts WHERE user_id = :u
                """)
                .param("u", userId)
                .query((rs, row) -> new LiftRecord(rs.getObject("id", UUID.class), rs.getObject("gym_id", UUID.class),
                        LiftType.valueOf(rs.getString("lift_type")),
                        VerificationStatus.valueOf(rs.getString("verification_status")), rs.getBigDecimal("weight_kg"),
                        rs.getInt("reps"), instant(rs, "performed_at"), instant(rs, "created_at")))
                .list();
    }

    /**
     * Counts a lifter's posts, follows and the most likes on one of their posts. Follows and likes
     * from deleted or banned accounts do not count.
     *
     * @param userId the lifter
     * @return the counts
     */
    public ProgressFacts.Social social(UUID userId) {
        return jdbc.sql("""
                SELECT
                  (SELECT count(*) FROM posts p WHERE p.user_id = :u) AS posts,
                  (SELECT count(*) FROM follows f JOIN users o ON o.id = f.followee_id
                   WHERE f.follower_id = :u AND f.status = 'ACCEPTED'
                     AND o.deleted_at IS NULL AND o.banned_at IS NULL) AS following,
                  (SELECT count(*) FROM follows f JOIN users o ON o.id = f.follower_id
                   WHERE f.followee_id = :u AND f.status = 'ACCEPTED'
                     AND o.deleted_at IS NULL AND o.banned_at IS NULL) AS followers,
                  (SELECT count(*) FROM follows f
                   JOIN follows back ON back.follower_id = f.followee_id AND back.followee_id = f.follower_id
                                    AND back.status = 'ACCEPTED'
                   JOIN users o ON o.id = f.followee_id
                   WHERE f.follower_id = :u AND f.status = 'ACCEPTED'
                     AND o.deleted_at IS NULL AND o.banned_at IS NULL) AS friends,
                  (SELECT COALESCE(max(n), 0) FROM (
                     SELECT count(*) AS n FROM likes l
                     JOIN posts p ON p.id = l.post_id
                     JOIN users o ON o.id = l.user_id
                     WHERE p.user_id = :u AND l.user_id <> :u AND o.deleted_at IS NULL AND o.banned_at IS NULL
                     GROUP BY l.post_id) per_post) AS most_likes
                """)
                .param("u", userId)
                .query((rs, row) -> new ProgressFacts.Social(rs.getLong("posts"), rs.getLong("following"),
                        rs.getLong("followers"), rs.getLong("friends"), rs.getLong("most_likes")))
                .single();
    }

    /**
     * Finds who wrote a post.
     *
     * @param postId the post
     * @return the author, or empty if the post is gone
     */
    public Optional<UUID> postAuthor(UUID postId) {
        return jdbc.sql("SELECT user_id FROM posts WHERE id = :p")
                .param("p", postId)
                .query(UUID.class)
                .optional();
    }

    /**
     * Reads a lifter's XP entries that have not been taken back.
     *
     * @param userId the lifter
     * @return the entries
     */
    public List<XpEntry> liveXp(UUID userId) {
        return jdbc.sql("""
                SELECT source, source_key, lift_id, local_date, amount
                FROM xp_events WHERE user_id = :u AND reversed_at IS NULL
                """)
                .param("u", userId)
                .query((rs, row) -> new XpEntry(XpSource.valueOf(rs.getString("source")), rs.getString("source_key"),
                        rs.getObject("lift_id", UUID.class), rs.getObject("local_date", LocalDate.class),
                        rs.getInt("amount")))
                .list();
    }

    /**
     * Adds an XP entry, unless a live one with the same source and key exists.
     *
     * @param id the new id
     * @param userId the lifter
     * @param entry the entry
     * @param now the current time
     * @return {@code true} if it was added
     */
    public boolean addXp(UUID id, UUID userId, XpEntry entry, Instant now) {
        return jdbc.sql("""
                INSERT INTO xp_events (id, user_id, source, source_key, lift_id, local_date, amount, created_at)
                VALUES (:id, :u, :source, :key, :lift, :day, :amount, :now)
                ON CONFLICT (user_id, source, source_key) WHERE reversed_at IS NULL DO NOTHING
                """)
                .param("id", id)
                .param("u", userId)
                .param("source", entry.source().name())
                .param("key", entry.sourceKey())
                .param("lift", entry.liftId())
                .param("day", entry.localDate())
                .param("amount", entry.amount())
                .param("now", utc(now))
                .update() == 1;
    }

    /**
     * Takes back a live XP entry.
     *
     * @param userId the lifter
     * @param source its source
     * @param sourceKey its key
     * @param now the current time
     */
    public void reverseXp(UUID userId, XpSource source, String sourceKey, Instant now) {
        jdbc.sql("""
                UPDATE xp_events SET reversed_at = :now
                WHERE user_id = :u AND source = :source AND source_key = :key AND reversed_at IS NULL
                """)
                .param("u", userId)
                .param("source", source.name())
                .param("key", sourceKey)
                .param("now", utc(now))
                .update();
    }

    /**
     * Counts live entries of one source on one local day, for daily limits.
     *
     * @param userId the lifter
     * @param source the source
     * @param day the local date
     * @return the count
     */
    public long countOnDay(UUID userId, XpSource source, LocalDate day) {
        return jdbc.sql("""
                SELECT count(*) FROM xp_events
                WHERE user_id = :u AND source = :source AND local_date = :day AND reversed_at IS NULL
                """)
                .param("u", userId)
                .param("source", source.name())
                .param("day", day)
                .query(Long.class)
                .single();
    }

    /**
     * Returns whether taking first place on a board already paid XP since a time.
     *
     * @param userId the lifter
     * @param boardKey the gym, lift and board, as {@code BoardMove.boardKey()}
     * @param since the start of the cooldown
     * @return {@code true} if it did
     */
    public boolean tookFirstSince(UUID userId, String boardKey, Instant since) {
        return jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM xp_events
                               WHERE user_id = :u AND source = 'TOOK_FIRST' AND reversed_at IS NULL
                                 AND starts_with(source_key, :prefix) AND created_at >= :since)
                """)
                .param("u", userId)
                .param("prefix", boardKey + ":")
                .param("since", utc(since))
                .query(Boolean.class)
                .single();
    }

    /**
     * Adds up a lifter's live XP.
     *
     * @param userId the lifter
     * @return the total
     */
    public long liveTotal(UUID userId) {
        return jdbc.sql("SELECT COALESCE(sum(amount), 0) FROM xp_events WHERE user_id = :u AND reversed_at IS NULL")
                .param("u", userId)
                .query(Long.class)
                .single();
    }

    /**
     * Reads a lifter's earned achievements. Keys no longer in the code are skipped.
     *
     * @param userId the lifter
     * @return the achievements, by achievement
     */
    public Map<Achievement, EarnedRow> earned(UUID userId) {
        Map<Achievement, EarnedRow> earned = new EnumMap<>(Achievement.class);
        jdbc.sql("""
                SELECT achievement_key, earned_at, lift_id, verified, seen_at
                FROM user_achievements WHERE user_id = :u
                """)
                .param("u", userId)
                .query((rs, row) -> {
                    Instant earnedAt = instant(rs, "earned_at");
                    UUID liftId = rs.getObject("lift_id", UUID.class);
                    boolean verified = rs.getBoolean("verified");
                    Instant seenAt = nullableInstant(rs, "seen_at");
                    return Achievement.byKey(rs.getString("achievement_key"))
                            .map(a -> new EarnedRow(a, earnedAt, liftId, verified, seenAt));
                })
                .list()
                .forEach(row -> row.ifPresent(r -> earned.put(r.achievement(), r)));
        return earned;
    }

    /**
     * Records an earned achievement.
     *
     * @param userId the lifter
     * @param achievement the achievement
     * @param liftId the lift that unlocked it, or {@code null}
     * @param verified whether a verified lift reached it
     * @param now the current time
     * @param seen whether to mark it shown already (backfill and quiet re-checks)
     * @return {@code true} if it was new
     */
    public boolean addAchievement(UUID userId, Achievement achievement, UUID liftId, boolean verified, Instant now,
            boolean seen) {
        return jdbc.sql("""
                INSERT INTO user_achievements (user_id, achievement_key, earned_at, lift_id, verified, seen_at)
                VALUES (:u, :key, :now, :lift, :verified, :seen)
                ON CONFLICT (user_id, achievement_key) DO NOTHING
                """)
                .param("u", userId)
                .param("key", achievement.key())
                .param("now", utc(now))
                .param("lift", liftId)
                .param("verified", verified)
                .param("seen", seen ? utc(now) : null)
                .update() == 1;
    }

    /**
     * Sets whether an achievement shows the green check.
     *
     * @param userId the lifter
     * @param achievement the achievement
     * @param verified the new value
     */
    public void setVerified(UUID userId, Achievement achievement, boolean verified) {
        jdbc.sql("UPDATE user_achievements SET verified = :v WHERE user_id = :u AND achievement_key = :key")
                .param("u", userId)
                .param("key", achievement.key())
                .param("v", verified)
                .update();
    }

    /**
     * Deletes the achievements a lift unlocked. They also leave the showcase.
     *
     * @param userId the lifter
     * @param liftId the lift
     * @return the keys deleted
     */
    public List<String> deleteAchievementsOf(UUID userId, UUID liftId) {
        return jdbc.sql("DELETE FROM user_achievements WHERE user_id = :u AND lift_id = :lift RETURNING achievement_key")
                .param("u", userId)
                .param("lift", liftId)
                .query(String.class)
                .list();
    }

    /**
     * Reads the first places a lifter is remembered to hold.
     *
     * @param userId the lifter
     * @return the rows
     */
    public List<FirstPlaceRow> firstPlaces(UUID userId) {
        return jdbc.sql("SELECT gym_id, lift_type, tier, since FROM first_places WHERE user_id = :u")
                .param("u", userId)
                .query((rs, row) -> new FirstPlaceRow(new FirstPlace(rs.getObject("gym_id", UUID.class),
                        LiftType.valueOf(rs.getString("lift_type")), VerificationStatus.valueOf(rs.getString("tier"))),
                        instant(rs, "since")))
                .list();
    }

    /**
     * Remembers that a lifter holds a first place from now, unless already remembered.
     *
     * @param userId the lifter
     * @param place the first place
     * @param now the current time
     */
    public void addFirstPlace(UUID userId, FirstPlace place, Instant now) {
        jdbc.sql("""
                INSERT INTO first_places (user_id, gym_id, lift_type, tier, since) VALUES (:u, :gym, :lift, :tier, :now)
                ON CONFLICT (user_id, gym_id, lift_type, tier) DO NOTHING
                """)
                .param("u", userId)
                .param("gym", place.gymId())
                .param("lift", place.liftType().name())
                .param("tier", place.tier().name())
                .param("now", utc(now))
                .update();
    }

    /**
     * Forgets a first place for one lifter.
     *
     * @param userId the lifter
     * @param place the first place
     */
    public void removeFirstPlace(UUID userId, FirstPlace place) {
        jdbc.sql("DELETE FROM first_places WHERE user_id = :u AND gym_id = :gym AND lift_type = :lift AND tier = :tier")
                .param("u", userId)
                .param("gym", place.gymId())
                .param("lift", place.liftType().name())
                .param("tier", place.tier().name())
                .update();
    }

    /**
     * Forgets a first place for everyone except its new holder.
     *
     * @param holderId the lifter who just took it
     * @param place the first place
     */
    public void removeFirstPlaceOfOthers(UUID holderId, FirstPlace place) {
        jdbc.sql("""
                DELETE FROM first_places
                WHERE gym_id = :gym AND lift_type = :lift AND tier = :tier AND user_id <> :u
                """)
                .param("u", holderId)
                .param("gym", place.gymId())
                .param("lift", place.liftType().name())
                .param("tier", place.tier().name())
                .update();
    }

    /**
     * Lists lifters who have held a first place since before a time and do not yet have King of the
     * Hill.
     *
     * @param heldSince the latest start that counts
     * @param limit the most lifters
     * @return their ids
     */
    public List<UUID> kingOfTheHillCandidates(Instant heldSince, int limit) {
        return jdbc.sql("""
                SELECT DISTINCT fp.user_id FROM first_places fp
                WHERE fp.since <= :since
                  AND NOT EXISTS (SELECT 1 FROM user_achievements ua
                                  WHERE ua.user_id = fp.user_id AND ua.achievement_key = :key)
                LIMIT :limit
                """)
                .param("since", utc(heldSince))
                .param("key", Achievement.KING_OF_THE_HILL.key())
                .param("limit", limit)
                .query(UUID.class)
                .list();
    }

    /**
     * Lists live accounts whose progress was never checked, or was checked with older rules.
     *
     * @param rulesVersion the current rules version
     * @param limit the most accounts
     * @return their ids
     */
    public List<UUID> needingBackfill(int rulesVersion, int limit) {
        return jdbc.sql("""
                SELECT u.id FROM users u
                LEFT JOIN user_progress p ON p.user_id = u.id
                WHERE u.deleted_at IS NULL AND (p.user_id IS NULL OR p.rules_version < :version)
                ORDER BY u.id
                LIMIT :limit
                """)
                .param("version", rulesVersion)
                .param("limit", limit)
                .query(UUID.class)
                .list();
    }

    /**
     * Reads a lifter's showcase.
     *
     * @param userId the lifter
     * @return the achievement keys, by slot
     */
    public List<String> showcase(UUID userId) {
        return jdbc.sql("SELECT achievement_key FROM achievement_showcase WHERE user_id = :u ORDER BY slot")
                .param("u", userId)
                .query(String.class)
                .list();
    }

    /**
     * Replaces a lifter's showcase. The keys must be earned; the foreign key refuses others.
     *
     * @param userId the lifter
     * @param keys up to 3 keys, in slot order
     */
    public void replaceShowcase(UUID userId, List<String> keys) {
        jdbc.sql("DELETE FROM achievement_showcase WHERE user_id = :u").param("u", userId).update();
        for (int i = 0; i < keys.size(); i++) {
            jdbc.sql("INSERT INTO achievement_showcase (user_id, slot, achievement_key) VALUES (:u, :slot, :key)")
                    .param("u", userId)
                    .param("slot", i + 1)
                    .param("key", keys.get(i))
                    .update();
        }
    }

    /**
     * Reads a lifter's XP entries for their data export, newest first.
     *
     * @param userId the lifter
     * @return the entries with their times
     */
    public List<ExportedXp> xpHistory(UUID userId) {
        return jdbc.sql("""
                SELECT source, source_key, amount, created_at, reversed_at
                FROM xp_events WHERE user_id = :u ORDER BY created_at DESC, id DESC
                """)
                .param("u", userId)
                .query((rs, row) -> new ExportedXp(rs.getString("source"), rs.getString("source_key"),
                        rs.getInt("amount"), instant(rs, "created_at"), nullableInstant(rs, "reversed_at")))
                .list();
    }

    /**
     * One XP entry in the data export.
     *
     * @param source where it came from
     * @param sourceKey what it was for
     * @param amount the XP
     * @param createdAt when
     * @param reversedAt when it was taken back, or {@code null}
     */
    public record ExportedXp(String source, String sourceKey, int amount, Instant createdAt, Instant reversedAt) {
    }

    /**
     * Deletes everything progress holds about an account, for account deletion.
     *
     * @param userId the account
     */
    public void deleteAllFor(UUID userId) {
        jdbc.sql("DELETE FROM achievement_showcase WHERE user_id = :u").param("u", userId).update();
        jdbc.sql("DELETE FROM user_achievements WHERE user_id = :u").param("u", userId).update();
        jdbc.sql("DELETE FROM xp_events WHERE user_id = :u").param("u", userId).update();
        jdbc.sql("DELETE FROM first_places WHERE user_id = :u").param("u", userId).update();
        jdbc.sql("DELETE FROM user_progress WHERE user_id = :u").param("u", userId).update();
    }

    private static ProgressRow progressRow(ResultSet rs, int row) throws SQLException {
        return new ProgressRow(rs.getLong("total_xp"), rs.getInt("level"), rs.getInt("level_seen"),
                rs.getString("time_zone"), rs.getInt("rules_version"));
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
