package com.liftboard.lifts.service;

import com.liftboard.common.error.ApiException;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.common.error.FieldViolation;
import com.liftboard.common.error.RateLimitedException;
import com.liftboard.common.id.Ids;
import com.liftboard.common.outbox.OutboxWriter;
import com.liftboard.common.text.ContentFilter;
import com.liftboard.common.text.Text;
import com.liftboard.gyms.domain.GeoPoint;
import com.liftboard.gyms.domain.GymStatus;
import com.liftboard.gyms.service.GymMapService;
import com.liftboard.gyms.service.GymViews.GymDetails;
import com.liftboard.lifts.domain.Lift;
import com.liftboard.lifts.domain.LiftChanged;
import com.liftboard.lifts.domain.LiftCursor;
import com.liftboard.lifts.domain.LiftSummary;
import com.liftboard.lifts.domain.LifterSnapshot;
import com.liftboard.lifts.repository.LiftQueries;
import com.liftboard.lifts.repository.LiftRepository;
import com.liftboard.lifts.service.LiftViews.GymLift;
import com.liftboard.lifts.service.LiftViews.LiftPage;
import com.liftboard.lifts.service.LiftViews.LogLiftCommand;
import com.liftboard.users.domain.AgePolicy;
import com.liftboard.users.domain.BodyWeightEntry;
import com.liftboard.users.service.ProfileService;
import com.liftboard.users.service.ProfileViews.ActivityAccess;
import com.liftboard.users.service.ProfileViews.LifterFacts;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Logging, deleting and listing lifts (docs/PLAN.md section 5.4). The user always comes from the
 * access token; a lift can only be deleted by its owner.
 *
 * <p>Logging a lift writes a {@link LiftChanged} outbox event in the same transaction; the
 * leaderboard feature handles it (docs/adr/0011).
 */
@Service
public class LiftService {

    /** At most this many lifts per user in any 24 hours. */
    public static final int MAX_LIFTS_PER_DAY = 20;
    static final Duration DAY = Duration.ofDays(1);
    /** The latest body weight must be newer than this to log a lift. */
    public static final Duration BODY_WEIGHT_MAX_AGE = Duration.ofDays(30);
    /** A lift logged further than this from the gym is flagged for moderators. A soft signal only. */
    public static final double FAR_FROM_GYM_METERS = 300;
    /** The most rows one history page returns. */
    public static final int MAX_PAGE_SIZE = 50;
    /** Links allowed in a note before it counts as spam. */
    static final int MAX_NOTE_LINKS = 1;

    private final LiftRepository lifts;
    private final LiftQueries queries;
    private final GymMapService gyms;
    private final ProfileService profiles;
    private final OutboxWriter outbox;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param lifts lift records
     * @param queries lift lists
     * @param gyms checks the gym and names gyms in lists
     * @param profiles the lifter's private facts and profile visibility
     * @param outbox announces changes to the leaderboard
     * @param clock the application clock
     */
    public LiftService(LiftRepository lifts, LiftQueries queries, GymMapService gyms, ProfileService profiles,
            OutboxWriter outbox, Clock clock) {
        this.lifts = lifts;
        this.queries = queries;
        this.gyms = gyms;
        this.profiles = profiles;
        this.outbox = outbox;
        this.clock = clock;
    }

    /**
     * Logs a lift for the caller. Checks the values, the gym, the daily limit and that the body
     * weight is recent, then saves the lift with a snapshot of the lifter. The lift always starts
     * on the Unverified board.
     *
     * @param userId the caller
     * @param command the lift
     * @return the saved lift
     * @throws ApiException {@code VALIDATION_FAILED} for a value out of range, a closed gym or a
     *     missing or old body weight; {@code NOT_FOUND} for an unknown gym; {@code RATE_LIMITED}
     *     after {@value #MAX_LIFTS_PER_DAY} lifts in 24 hours
     */
    @Transactional
    public GymLift log(UUID userId, LogLiftCommand command) {
        checkValues(command);
        GymDetails gym = gyms.get(command.gymId());
        if (gym.status() != GymStatus.ACTIVE) {
            throw invalid("gymId", "this gym is closed");
        }
        Instant now = clock.instant();
        queries.lockLogging(userId);
        enforceDailyLimit(userId, now);
        if (command.bodyWeightKg() != null) {
            profiles.recordBodyWeight(userId, command.bodyWeightKg(), null);
        }
        LifterSnapshot snapshot = snapshotOf(profiles.lifterFacts(userId), now);
        Boolean farFromGym = command.latitude() == null ? null
                : gym.position().distanceMeters(new GeoPoint(command.latitude(), command.longitude())) > FAR_FROM_GYM_METERS;

        Lift lift = lifts.save(Lift.log(Ids.newId(clock), userId, gym.id(), command.liftType(), command.weightKg(),
                command.reps(), snapshot, farFromGym, command.note(), now));
        outbox.append(LiftChanged.EVENT_TYPE, lift.changed());
        return new GymLift(summary(lift), gym.name());
    }

    /**
     * Deletes one of the caller's lifts. Boards and records update straight away.
     *
     * @param userId the caller
     * @param liftId the lift
     * @throws ApiException {@code NOT_FOUND} if there is no such lift or it belongs to someone else;
     *     the two cases look the same, so nobody learns that another user's lift exists
     */
    @Transactional
    public void delete(UUID userId, UUID liftId) {
        Lift lift = lifts.findByIdAndUserId(liftId, userId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Lift not found."));
        lifts.delete(lift);
        lifts.flush();
        outbox.append(LiftChanged.EVENT_TYPE, lift.changed());
    }

    /**
     * Returns one of the caller's own lifts, for features that act on it (a record post).
     *
     * @param userId the caller
     * @param liftId the lift
     * @return the lift
     * @throws ApiException {@code NOT_FOUND} if there is no such lift or it belongs to someone else
     */
    @Transactional(readOnly = true)
    public LiftSummary owned(UUID userId, UUID liftId) {
        return lifts.findByIdAndUserId(liftId, userId).map(LiftService::summary)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Lift not found."));
    }

    /**
     * Returns the gym of a user's most recent lift, for features that need "where this lifter
     * trains" without asking for the phone's location (the Nearby feed).
     *
     * @param userId the user
     * @return the gym, or empty if they have logged no lifts
     */
    @Transactional(readOnly = true)
    public Optional<UUID> latestGymOf(UUID userId) {
        return queries.history(userId, null, 1).stream().findFirst().map(LiftSummary::gymId);
    }

    /**
     * Lists a user's lifts, newest first, if the caller may see them.
     *
     * @param viewerId the caller
     * @param username whose lifts
     * @param cursor where the previous page ended, or {@code null}
     * @param limit the most rows, 1 to {@value #MAX_PAGE_SIZE}
     * @return one page
     * @throws ApiException {@code NOT_FOUND} for an unknown user; {@code FORBIDDEN} for a private
     *     profile; {@code VALIDATION_FAILED} for a bad cursor or limit
     */
    @Transactional(readOnly = true)
    public LiftPage history(UUID viewerId, String username, String cursor, int limit) {
        if (limit < 1 || limit > MAX_PAGE_SIZE) {
            throw invalid("limit", "must be between 1 and " + MAX_PAGE_SIZE);
        }
        LiftCursor after;
        try {
            after = cursor == null || cursor.isBlank() ? null : LiftCursor.decode(cursor);
        } catch (IllegalArgumentException e) {
            throw invalid("cursor", "is not valid");
        }
        ActivityAccess access = profiles.activityAccess(viewerId, username);
        if (!access.visible()) {
            throw new ApiException(ErrorCode.FORBIDDEN, "This profile is private.");
        }
        List<LiftSummary> rows = queries.history(access.userId(), after, limit + 1);
        boolean more = rows.size() > limit;
        List<LiftSummary> page = more ? rows.subList(0, limit) : rows;
        Map<UUID, String> names = gyms.names(page.stream().map(LiftSummary::gymId).toList());
        String next = more ? new LiftCursor(page.getLast().performedAt(), page.getLast().id()).encode() : null;
        return new LiftPage(page.stream().map(l -> new GymLift(l, names.get(l.gymId()))).toList(), next);
    }

    private void checkValues(LogLiftCommand command) {
        List<FieldViolation> problems = new ArrayList<>();
        collect(problems, () -> Lift.checkWeight(command.liftType(), command.weightKg()));
        collect(problems, () -> Lift.checkReps(command.reps()));
        collect(problems, () -> Lift.checkNote(command.note()));
        ContentFilter.standard().check(Text.multiLine(command.note()), MAX_NOTE_LINKS)
                .ifPresent(p -> problems.add(new FieldViolation("note", p.message())));
        if ((command.latitude() == null) != (command.longitude() == null)) {
            problems.add(new FieldViolation("latitude", "latitude and longitude must be given together"));
        } else if (command.latitude() != null) {
            collect(problems, () -> new GeoPoint(command.latitude(), command.longitude()));
        }
        BigDecimal bodyWeight = command.bodyWeightKg();
        if (bodyWeight != null && (bodyWeight.compareTo(BodyWeightEntry.MIN_KG) < 0
                || bodyWeight.compareTo(BodyWeightEntry.MAX_KG) > 0 || bodyWeight.stripTrailingZeros().scale() > 2)) {
            problems.add(new FieldViolation("bodyWeightKg", "must be between 25 and 350 kg with at most 2 decimals"));
        }
        if (!problems.isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "The lift was not accepted.", problems, null);
        }
    }

    private void enforceDailyLimit(UUID userId, Instant now) {
        Instant windowStart = now.minus(DAY);
        if (lifts.countByUserIdAndPerformedAtAfter(userId, windowStart) < MAX_LIFTS_PER_DAY) {
            return;
        }
        Duration wait = lifts.findFirstByUserIdAndPerformedAtAfterOrderByPerformedAtAsc(userId, windowStart)
                .map(oldest -> Duration.between(now, oldest.performedAt().plus(DAY)))
                .filter(d -> !d.isNegative())
                .orElse(Duration.ofMinutes(1));
        throw new RateLimitedException(wait);
    }

    private LifterSnapshot snapshotOf(LifterFacts facts, Instant now) {
        if (facts.bodyWeightKg() == null || facts.bodyWeightRecordedAt().isBefore(now.minus(BODY_WEIGHT_MAX_AGE))) {
            throw invalid("bodyWeightKg", "record your body weight first; it must be less than 30 days old");
        }
        int age = AgePolicy.ageOn(facts.birthDate(), LocalDate.ofInstant(now, ZoneOffset.UTC));
        return new LifterSnapshot(facts.bodyWeightKg(), age, facts.division());
    }

    private static LiftSummary summary(Lift lift) {
        return new LiftSummary(lift.id(), lift.gymId(), lift.liftType(), lift.weightKg(), lift.reps(), lift.e1rmKg(),
                lift.verificationStatus(), lift.performedAt(), lift.note().orElse(null));
    }

    private static void collect(List<FieldViolation> problems, Runnable check) {
        try {
            check.run();
        } catch (IllegalArgumentException e) {
            String message = e.getMessage();
            int space = message.indexOf(' ');
            problems.add(new FieldViolation(space > 0 ? message.substring(0, space) : "request", message));
        }
    }

    private static ApiException invalid(String field, String message) {
        return new ApiException(ErrorCode.VALIDATION_FAILED, "The lift was not accepted.",
                List.of(new FieldViolation(field, message)), null);
    }
}
