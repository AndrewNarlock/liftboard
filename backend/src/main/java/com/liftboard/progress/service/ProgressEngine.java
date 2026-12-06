package com.liftboard.progress.service;

import com.liftboard.common.id.Ids;
import com.liftboard.leaderboard.domain.LeaderboardStore;
import com.liftboard.lifts.domain.VerificationStatus;
import com.liftboard.notifications.domain.NewNotification;
import com.liftboard.notifications.service.Notifier;
import com.liftboard.progress.domain.Achievement;
import com.liftboard.progress.domain.Achievement.Scope;
import com.liftboard.progress.domain.AchievementRules;
import com.liftboard.progress.domain.BoardMove;
import com.liftboard.progress.domain.FirstPlace;
import com.liftboard.progress.domain.Levels;
import com.liftboard.progress.domain.LiftHistory;
import com.liftboard.progress.domain.LiftRecord;
import com.liftboard.progress.domain.ProgressFacts;
import com.liftboard.progress.domain.ProgressFacts.Moment;
import com.liftboard.progress.domain.XpAmounts;
import com.liftboard.progress.domain.XpEntry;
import com.liftboard.progress.domain.XpPlanner;
import com.liftboard.progress.domain.XpSource;
import com.liftboard.progress.repository.ProgressQueries;
import com.liftboard.progress.repository.ProgressQueries.EarnedRow;
import com.liftboard.progress.repository.ProgressQueries.FirstPlaceRow;
import com.liftboard.progress.repository.ProgressQueries.ProgressRow;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Brings one lifter's XP, level and achievements up to date (docs/PLAN.md section 18,
 * docs/adr/0021). Every outbox handler and job of this feature ends here.
 *
 * <p>A run locks the lifter's progress row first, so two events for one person run one after the
 * other and cannot both pass a daily limit. It reconciles lift XP with the lifts that exist, pays
 * board XP for a board move, syncs the first places it remembers, decides new achievements, then
 * adds up the ledger for the total and level. Running it again with nothing new changes nothing.
 */
@Component
public class ProgressEngine {

    /**
     * The version of the rules. Raise it when an achievement or XP rule changes, and the backfill job
     * re-checks every account quietly.
     */
    public static final int RULES_VERSION = 1;
    /** Top places that count as the podium. */
    static final int PODIUM_PLACES = 3;

    private final ProgressQueries queries;
    private final LeaderboardStore leaderboard;
    private final Notifier notifier;
    private final ProgressProperties properties;
    private final XpAmounts amounts;
    private final Clock clock;

    /**
     * What to re-check and what happened.
     *
     * @param scopes which facts to load
     * @param move a board move to pay XP for, or {@code null}
     * @param removedLiftId a lift a moderator removed, whose achievements are taken back, or {@code null}
     * @param quiet {@code true} to record new achievements and levels as already shown, with no
     *     notification (backfill, and re-checks after a removal)
     * @param backfill {@code true} when the backfill job runs it: records the rules version and links
     *     no achievement to a lift
     */
    public record Check(Set<Scope> scopes, BoardMove move, UUID removedLiftId, boolean quiet, boolean backfill) {

        /** Copies the scopes. */
        public Check {
            scopes = scopes.isEmpty() ? EnumSet.noneOf(Scope.class) : EnumSet.copyOf(scopes);
        }

        /**
         * A plain re-check.
         *
         * @param scopes which facts to load
         * @return the check
         */
        public static Check of(Set<Scope> scopes) {
            return new Check(scopes, null, null, false, false);
        }

        /** @return a quiet re-check of everything, for the backfill job */
        public static Check forBackfill() {
            return new Check(EnumSet.allOf(Scope.class), null, null, true, true);
        }
    }

    /**
     * Creates the engine.
     *
     * @param queries progress data
     * @param leaderboard the first places a lifter holds
     * @param notifier tells lifters about new achievements
     * @param properties XP amounts and switches
     * @param clock the application clock
     */
    public ProgressEngine(ProgressQueries queries, LeaderboardStore leaderboard, Notifier notifier,
            ProgressProperties properties, Clock clock) {
        this.queries = queries;
        this.leaderboard = leaderboard;
        this.notifier = notifier;
        this.properties = properties;
        this.amounts = properties.xp().amounts();
        this.clock = clock;
    }

    /**
     * Brings one lifter's progress up to date. Does nothing for a deleted account.
     *
     * @param userId the lifter
     * @param check what to re-check
     */
    @Transactional
    public void run(UUID userId, Check check) {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(check, "check");
        if (!queries.isLive(userId)) {
            return;
        }
        Instant now = clock.instant();
        queries.ensureRow(userId, check.backfill() ? 0 : RULES_VERSION, now);
        ProgressRow row = queries.lock(userId).orElseThrow();
        ZoneId zone = zoneOf(row.timeZone());

        if (check.removedLiftId() != null) {
            for (String key : queries.deleteAchievementsOf(userId, check.removedLiftId())) {
                queries.reverseXp(userId, XpSource.ACHIEVEMENT, key, now);
            }
        }

        LiftHistory history = null;
        if (check.scopes().contains(Scope.LIFTS)) {
            history = new LiftHistory(queries.lifts(userId), zone);
            XpPlanner.Plan plan = XpPlanner.forLifts(history, queries.liveXp(userId), amounts,
                    properties.premiumAchievements());
            plan.reversals().forEach(e -> queries.reverseXp(userId, e.source(), e.sourceKey(), now));
            plan.grants().forEach(e -> queries.addXp(Ids.newId(clock), userId, e, now));
        }

        ProgressFacts.Boards boards = check.scopes().contains(Scope.BOARDS)
                ? boards(userId, check.move(), zone, now) : null;
        ProgressFacts.Social social = check.scopes().contains(Scope.SOCIAL) ? queries.social(userId) : null;
        Boolean founding = check.scopes().contains(Scope.ACCOUNT) ? foundingLifter(userId) : null;
        ProgressFacts facts = new ProgressFacts(history, social, boards, founding);

        Map<Achievement, EarnedRow> earned = queries.earned(userId);
        UUID attribution = attribution(check, history);
        for (Achievement achievement : AchievementRules.newlyEarned(facts, earned.keySet(),
                properties.premiumAchievements())) {
            boolean verified = history != null && AchievementRules.verifiedBy(achievement, history);
            UUID liftId = achievement.scope() == Scope.LIFTS || achievement.scope() == Scope.BOARDS ? attribution : null;
            if (queries.addAchievement(userId, achievement, liftId, verified, now, check.quiet())) {
                queries.addXp(Ids.newId(clock), userId,
                        new XpEntry(XpSource.ACHIEVEMENT, achievement.key(), liftId, null, achievement.xp()), now);
                if (!check.quiet()) {
                    notifier.notify(NewNotification.achievement(userId, achievement.key(), achievement.title()));
                }
            }
        }
        if (history != null) {
            for (EarnedRow done : earned.values()) {
                boolean verified = AchievementRules.verifiedBy(done.achievement(), history);
                if (verified != done.verified()) {
                    queries.setVerified(userId, done.achievement(), verified);
                }
            }
        }

        long total = queries.liveTotal(userId);
        int level = Levels.levelFor(total);
        int levelSeen = check.quiet() ? level : Math.min(row.levelSeen(), level);
        queries.saveTotals(userId, total, level, levelSeen, check.backfill() ? RULES_VERSION : null, now);
    }

    private ProgressFacts.Boards boards(UUID userId, BoardMove move, ZoneId zone, Instant now) {
        Set<Moment> moments = EnumSet.noneOf(Moment.class);
        if (move != null) {
            LocalDate today = LocalDate.ofInstant(now, zone);
            boolean recent = move.tookFirst()
                    && queries.tookFirstSince(userId, move.boardKey(), now.minus(amounts.tookFirstCooldown()));
            long passesToday = queries.countOnDay(userId, XpSource.PASSED, today);
            XpPlanner.forBoardMove(move, today, passesToday, recent, amounts)
                    .forEach(e -> queries.addXp(Ids.newId(clock), userId, e, now));
            if (move.passed() > 0) {
                moments.add(Moment.PASSED_SOMEONE);
            }
            if (move.rank() != null && move.rank() <= PODIUM_PLACES) {
                moments.add(Moment.PODIUM);
                if (move.tier() == VerificationStatus.VERIFIED) {
                    moments.add(Moment.VERIFIED_PODIUM);
                }
            }
            if (move.rank() != null && move.rank() == 1) {
                queries.removeFirstPlaceOfOthers(userId, new FirstPlace(move.gymId(), move.liftType(), move.tier()));
            }
        }
        List<FirstPlace> held = leaderboard.recordsHeldBy(userId).stream()
                .map(r -> new FirstPlace(r.gymId(), r.liftType(), r.tier()))
                .toList();
        boolean longHeld = syncFirstPlaces(userId, held, now);
        return new ProgressFacts.Boards(held, moments, longHeld);
    }

    /**
     * Makes the remembered first places match the ones held now, and returns whether one has been
     * held for the King of the Hill period.
     */
    private boolean syncFirstPlaces(UUID userId, List<FirstPlace> held, Instant now) {
        Set<FirstPlace> holding = new HashSet<>(held);
        Set<FirstPlace> remembered = new HashSet<>();
        boolean longHeld = false;
        Instant cutoff = now.minus(properties.kingOfTheHill());
        for (FirstPlaceRow row : queries.firstPlaces(userId)) {
            if (holding.contains(row.place())) {
                remembered.add(row.place());
                longHeld |= !row.since().isAfter(cutoff);
            } else {
                queries.removeFirstPlace(userId, row.place());
            }
        }
        for (FirstPlace place : holding) {
            if (!remembered.contains(place)) {
                queries.addFirstPlace(userId, place, now);
            }
        }
        return longHeld;
    }

    private boolean foundingLifter(UUID userId) {
        LocalDate launch = properties.launchDate();
        if (launch == null) {
            return false;
        }
        Instant end = launch.atStartOfDay(ZoneOffset.UTC).toInstant().plus(properties.foundingWindow());
        return queries.signedUpAt(userId).map(signedUp -> signedUp.isBefore(end)).orElse(false);
    }

    private static UUID attribution(Check check, LiftHistory history) {
        if (check.backfill()) {
            return null;
        }
        if (check.move() != null) {
            return check.move().liftId();
        }
        return history == null ? null : history.newest().map(LiftRecord::id).orElse(null);
    }

    /**
     * Reads a stored time zone.
     *
     * @param timeZone an IANA zone
     * @return the zone, or UTC if it is not valid
     */
    static ZoneId zoneOf(String timeZone) {
        try {
            return ZoneId.of(timeZone);
        } catch (DateTimeException e) {
            return ZoneOffset.UTC;
        }
    }
}
