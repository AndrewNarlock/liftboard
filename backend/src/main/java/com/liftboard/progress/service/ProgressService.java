package com.liftboard.progress.service;

import com.liftboard.common.error.ApiException;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.common.error.FieldViolation;
import com.liftboard.leaderboard.domain.LeaderboardStore;
import com.liftboard.progress.domain.Achievement;
import com.liftboard.progress.domain.AchievementCategory;
import com.liftboard.progress.domain.AchievementRules;
import com.liftboard.progress.domain.BadgeTier;
import com.liftboard.progress.domain.FirstPlace;
import com.liftboard.progress.domain.Goal;
import com.liftboard.progress.domain.Levels;
import com.liftboard.progress.domain.LiftHistory;
import com.liftboard.progress.domain.ProgressFacts;
import com.liftboard.progress.repository.ProgressQueries;
import com.liftboard.progress.repository.ProgressQueries.EarnedRow;
import com.liftboard.progress.repository.ProgressQueries.ProgressRow;
import com.liftboard.users.service.ProfileService;
import com.liftboard.users.service.ProfileViews.ActivityAccess;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads and changes what a lifter sees of their progress (docs/PLAN.md section 18.5,
 * docs/adr/0021): their level and new unlocks, anyone's achievements page, the showcase and the
 * time zone. XP and achievements themselves only change in {@link ProgressEngine}.
 *
 * <p>Another lifter's achievements follow profile privacy: a followers-only profile shows only the
 * level to people who do not follow it, because plate badges reveal lift weights.
 */
@Service
public class ProgressService {

    /** The most badges shown under the name. */
    public static final int SHOWCASE_SIZE = 3;
    /** What a secret achievement is called until it is earned. */
    static final String SECRET_NAME = "Secret badge";
    /** How a secret achievement is described until it is earned. */
    static final String SECRET_DESCRIPTION = "Keep lifting to find it.";

    private final ProgressQueries queries;
    private final ProfileService profiles;
    private final LeaderboardStore leaderboard;
    private final ProgressProperties properties;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param queries progress data
     * @param profiles who may see whose achievements
     * @param leaderboard first places held, for progress toward board achievements
     * @param properties switches
     * @param clock the application clock
     */
    public ProgressService(ProgressQueries queries, ProfileService profiles, LeaderboardStore leaderboard,
            ProgressProperties properties, Clock clock) {
        this.queries = queries;
        this.profiles = profiles;
        this.leaderboard = leaderboard;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * A level and where it sits on the curve.
     *
     * @param level 1 to 999
     * @param totalXp the XP total
     * @param levelStartXp the total at which this level began
     * @param nextLevelXp the total at which the next level begins, or {@code null} at the top
     */
    public record LevelView(int level, long totalXp, long levelStartXp, Long nextLevelXp) {

        static LevelView of(long totalXp) {
            int level = Levels.levelFor(totalXp);
            Long next = level < Levels.MAX_LEVEL ? Levels.startOf(level + 1) : null;
            return new LevelView(level, totalXp, Levels.startOf(level), next);
        }
    }

    /**
     * One achievement as the app shows it.
     *
     * @param key the achievement; a placeholder for a secret not yet earned
     * @param name the badge's name
     * @param description how to earn it
     * @param category the section of the page
     * @param tier the badge's frame
     * @param xp the XP it gives
     * @param premium whether only a verified lift can earn it
     * @param secret whether it is hidden until earned
     * @param earnedAt when it was earned, or {@code null}
     * @param verified whether a verified lift reached it (plate clubs)
     * @param goal how far along the owner is, or {@code null} (earned, secret, or someone else's)
     */
    public record AchievementView(String key, String name, String description, AchievementCategory category,
            BadgeTier tier, int xp, boolean premium, boolean secret, Instant earnedAt, boolean verified, Goal goal) {

        /** @return {@code true} once earned */
        public boolean earned() {
            return earnedAt != null;
        }
    }

    /**
     * The caller's level, plus unlocks and a level-up the app has not shown yet.
     *
     * @param level the level
     * @param unseen achievements earned since the app last showed them, oldest first
     * @param levelUpFrom the level the app last celebrated, if the level has gone up since; otherwise
     *     {@code null}
     */
    public record MyProgress(LevelView level, List<AchievementView> unseen, Integer levelUpFrom) {
    }

    /**
     * Someone's achievements page.
     *
     * @param level their level; always shown
     * @param visible whether the caller may see their achievements
     * @param earnedCount how many they have earned
     * @param totalCount how many can be earned now
     * @param showcase the badges under their name, by slot
     * @param achievements earned ones for others; every one, with progress, for the owner
     */
    public record AchievementsPage(LevelView level, boolean visible, int earnedCount, int totalCount,
            List<AchievementView> showcase, List<AchievementView> achievements) {
    }

    /**
     * Reads the caller's level and anything new to celebrate.
     *
     * @param userId the caller
     * @return the progress
     */
    @Transactional(readOnly = true)
    public MyProgress mine(UUID userId) {
        Optional<ProgressRow> row = queries.find(userId);
        long total = row.map(ProgressRow::totalXp).orElse(0L);
        LevelView level = LevelView.of(total);
        List<AchievementView> unseen = queries.earned(userId).values().stream()
                .filter(e -> e.seenAt() == null && listed(e.achievement()))
                .sorted(Comparator.comparing(EarnedRow::earnedAt).thenComparing(e -> e.achievement().ordinal()))
                .map(ProgressService::earnedView)
                .toList();
        Integer levelUpFrom = row.filter(r -> r.level() > r.levelSeen()).map(ProgressRow::levelSeen).orElse(null);
        return new MyProgress(level, unseen, levelUpFrom);
    }

    /**
     * Marks every unlock and level-up as shown, so the app celebrates each once.
     *
     * @param userId the caller
     */
    @Transactional
    public void markSeen(UUID userId) {
        queries.markSeen(userId, clock.instant());
    }

    /**
     * Saves the phone's time zone, which decides the lifter's local days and weeks.
     *
     * @param userId the caller
     * @param timeZone an IANA zone, such as {@code America/Chicago}
     * @throws ApiException {@code VALIDATION_FAILED} for an unknown zone
     */
    @Transactional
    public void setTimeZone(UUID userId, String timeZone) {
        if (timeZone == null || !ZoneId.getAvailableZoneIds().contains(timeZone)) {
            throw invalid("timeZone", "is not a known time zone");
        }
        queries.saveTimeZone(userId, timeZone, clock.instant());
    }

    /**
     * Reads someone's achievements page.
     *
     * @param viewerId the caller
     * @param username whose page, ignoring case
     * @return the page
     * @throws ApiException {@code NOT_FOUND} if there is no such live account, or either person
     *     blocked the other
     */
    @Transactional(readOnly = true)
    public AchievementsPage page(UUID viewerId, String username) {
        ActivityAccess access = profiles.activityAccess(viewerId, username);
        return page(access.userId(), access.isSelf(), access.visible());
    }

    /**
     * Replaces the caller's showcase.
     *
     * @param userId the caller
     * @param keys up to {@value #SHOWCASE_SIZE} earned achievement keys, in the order to show them
     * @return the caller's achievements page afterwards
     * @throws ApiException {@code VALIDATION_FAILED} for too many keys, a repeated key, or a key the
     *     caller has not earned
     */
    @Transactional
    public AchievementsPage setShowcase(UUID userId, List<String> keys) {
        if (keys == null || keys.size() > SHOWCASE_SIZE) {
            throw invalid("keys", "must list at most " + SHOWCASE_SIZE + " achievements");
        }
        if (new HashSet<>(keys).size() != keys.size()) {
            throw invalid("keys", "must not repeat an achievement");
        }
        Map<Achievement, EarnedRow> earned = queries.earned(userId);
        for (String key : keys) {
            Optional<Achievement> achievement = Achievement.byKey(key);
            if (achievement.isEmpty() || !earned.containsKey(achievement.get()) || !listed(achievement.get())) {
                throw invalid("keys", "can only list achievements you have earned");
            }
        }
        queries.replaceShowcase(userId, keys);
        return page(userId, true, true);
    }

    private AchievementsPage page(UUID userId, boolean self, boolean visible) {
        LevelView level = LevelView.of(queries.find(userId).map(ProgressRow::totalXp).orElse(0L));
        List<Achievement> listed = EnumSet.allOf(Achievement.class).stream().filter(this::listed).toList();
        if (!visible) {
            return new AchievementsPage(level, false, 0, listed.size(), List.of(), List.of());
        }
        Map<Achievement, EarnedRow> earned = queries.earned(userId);
        ProgressFacts facts = self ? facts(userId) : null;
        List<AchievementView> views = new ArrayList<>();
        int secrets = 0;
        for (Achievement achievement : listed) {
            EarnedRow row = earned.get(achievement);
            if (row != null) {
                views.add(earnedView(row));
            } else if (self && achievement.secret()) {
                secrets++;
                views.add(new AchievementView("secret_" + secrets, SECRET_NAME, SECRET_DESCRIPTION,
                        achievement.category(), achievement.tier(), achievement.xp(), false, true, null, false, null));
            } else if (self) {
                views.add(new AchievementView(achievement.key(), achievement.title(), achievement.description(),
                        achievement.category(), achievement.tier(), achievement.xp(), achievement.premium(), false, null,
                        false, AchievementRules.goal(achievement, facts).orElse(null)));
            }
        }
        List<AchievementView> showcase = queries.showcase(userId).stream()
                .flatMap(key -> Achievement.byKey(key).stream())
                .filter(a -> earned.containsKey(a) && listed(a))
                .map(a -> earnedView(earned.get(a)))
                .toList();
        int earnedCount = (int) listed.stream().filter(earned::containsKey).count();
        return new AchievementsPage(level, true, earnedCount, listed.size(), showcase, views);
    }

    /** Loads every fact for the owner's progress bars; nothing is written. */
    private ProgressFacts facts(UUID userId) {
        ZoneId zone = queries.find(userId).map(r -> ProgressEngine.zoneOf(r.timeZone())).orElse(ZoneOffset.UTC);
        LiftHistory history = new LiftHistory(queries.lifts(userId), zone);
        List<FirstPlace> held = leaderboard.recordsHeldBy(userId).stream()
                .map(r -> new FirstPlace(r.gymId(), r.liftType(), r.tier()))
                .toList();
        Set<FirstPlace> holding = new HashSet<>(held);
        Instant cutoff = clock.instant().minus(properties.kingOfTheHill());
        boolean longHeld = queries.firstPlaces(userId).stream()
                .anyMatch(r -> holding.contains(r.place()) && !r.since().isAfter(cutoff));
        ProgressFacts.Boards boards = new ProgressFacts.Boards(held, Set.of(), longHeld);
        return new ProgressFacts(history, queries.social(userId), boards, Boolean.FALSE);
    }

    /** Premium achievements are listed only once they are switched on (Phase 7). */
    private boolean listed(Achievement achievement) {
        return properties.premiumAchievements() || !achievement.premium();
    }

    private static AchievementView earnedView(EarnedRow row) {
        Achievement a = row.achievement();
        return new AchievementView(a.key(), a.title(), a.description(), a.category(), a.tier(), a.xp(), a.premium(),
                a.secret(), row.earnedAt(), row.verified(), null);
    }

    private static ApiException invalid(String field, String message) {
        return new ApiException(ErrorCode.VALIDATION_FAILED, "The request was not accepted.",
                List.of(new FieldViolation(field, message)), null);
    }
}
