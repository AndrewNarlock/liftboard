package com.liftboard.leaderboard.service;

import com.liftboard.common.error.ApiException;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.common.error.FieldViolation;
import com.liftboard.gyms.service.GymMapService;
import com.liftboard.leaderboard.domain.AgeGroup;
import com.liftboard.leaderboard.domain.BeatThis;
import com.liftboard.leaderboard.domain.BoardCursor;
import com.liftboard.leaderboard.domain.BoardEntry;
import com.liftboard.leaderboard.domain.BoardPage;
import com.liftboard.leaderboard.domain.BoardQuery;
import com.liftboard.leaderboard.domain.BoardType;
import com.liftboard.leaderboard.domain.Brackets;
import com.liftboard.leaderboard.domain.LeaderboardStore;
import com.liftboard.leaderboard.domain.RecordHolder;
import com.liftboard.leaderboard.domain.WeightClass;
import com.liftboard.leaderboard.service.LeaderboardViews.BeatThisView;
import com.liftboard.leaderboard.service.LeaderboardViews.BoardOptions;
import com.liftboard.leaderboard.service.LeaderboardViews.BoardRequest;
import com.liftboard.leaderboard.service.LeaderboardViews.BoardRow;
import com.liftboard.leaderboard.service.LeaderboardViews.BoardView;
import com.liftboard.leaderboard.service.LeaderboardViews.Bracket;
import com.liftboard.leaderboard.service.LeaderboardViews.GymRecord;
import com.liftboard.leaderboard.service.LeaderboardViews.Lifter;
import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.domain.VerificationStatus;
import com.liftboard.media.service.MediaUrls;
import com.liftboard.users.domain.AgePolicy;
import com.liftboard.users.domain.Division;
import com.liftboard.users.service.ProfileService;
import com.liftboard.users.service.ProfileViews.LifterFacts;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gym boards, the "Beat this" card, record holders and filter options (docs/PLAN.md sections 5.3
 * and 13.10). Read-only.
 */
@Service
@Transactional(readOnly = true)
public class LeaderboardService {

    private final LeaderboardStore store;
    private final GymMapService gyms;
    private final ProfileService profiles;
    private final MediaUrls mediaUrls;
    private final LeaderboardProperties properties;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param store where rankings come from
     * @param gyms checks that the gym exists
     * @param profiles the caller's bracket, for "Beat this"
     * @param mediaUrls signs avatar URLs
     * @param properties page sizes and the Verified-board flag
     * @param clock the application clock
     */
    public LeaderboardService(LeaderboardStore store, GymMapService gyms, ProfileService profiles, MediaUrls mediaUrls,
            LeaderboardProperties properties, Clock clock) {
        this.store = store;
        this.gyms = gyms;
        this.profiles = profiles;
        this.mediaUrls = mediaUrls;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Reads one page of a gym's board, with the caller's own row.
     *
     * @param viewerId the caller
     * @param request the board, filters and page
     * @return the page
     * @throws ApiException {@code NOT_FOUND} for an unknown gym or a tier that is switched off;
     *     {@code VALIDATION_FAILED} for a bad filter, cursor or limit
     */
    public BoardView board(UUID viewerId, BoardRequest request) {
        gyms.get(request.gymId());
        requireTier(request.tier());
        WeightClass weightClass = weightClass(request.division(), request.weightClass());
        int limit = limit(request.limit());
        BoardCursor after = cursor(request.cursor());
        Instant since = request.range().since(clock.instant()).orElse(null);
        BoardQuery query = new BoardQuery(request.gymId(), request.board(), request.tier(), request.division(),
                request.ageGroup(), weightClass, since, request.singlesOnly(), viewerId);
        BoardPage page = store.page(query, after, limit);
        BoardRow viewer = rowOrNull(page.viewer(), viewerId);
        return new BoardView(request.board(), request.tier(), page.entries().stream().map(e -> row(e, viewerId)).toList(),
                page.next() == null ? null : page.next().encode(), viewer);
    }

    /**
     * Works out what the caller needs to take first place in their own bracket: their division,
     * their age group now and their weight class at their latest body weight, all time.
     *
     * @param viewerId the caller
     * @param gymId the gym
     * @param board the board
     * @param tier the tier
     * @return the card
     * @throws ApiException {@code NOT_FOUND} for an unknown gym or a tier that is switched off
     */
    public BeatThisView beatThis(UUID viewerId, UUID gymId, BoardType board, VerificationStatus tier) {
        gyms.get(gymId);
        requireTier(tier);
        LifterFacts facts = profiles.lifterFacts(viewerId);
        Division division = facts.division();
        AgeGroup ageGroup = Brackets.ageGroup(AgePolicy.ageOn(facts.birthDate(),
                LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC)));
        WeightClass weightClass = facts.bodyWeightKg() == null ? null
                : Brackets.weightClass(division, facts.bodyWeightKg());
        BoardQuery query = new BoardQuery(gymId, board, tier, division, ageGroup, weightClass, null, false, viewerId);
        BeatThis card = BeatThis.of(board, store.leaderExcluding(query, viewerId).orElse(null),
                store.entryOf(query, viewerId).orElse(null));
        return new BeatThisView(board, new Bracket(division, ageGroup, weightClass), rowOrNull(card.leader(), viewerId),
                rowOrNull(card.you(), viewerId), card.youLead(), card.gapKg(), card.targets());
    }

    /**
     * Returns who holds first place for each lift at a gym. With the Verified board on, a lift's
     * verified record is shown, falling back to its unverified record (labeled by tier) when it has
     * no verified one (docs/PLAN.md section 13.10).
     *
     * @param gymId the gym
     * @return at most one record per lift, in lift order
     * @throws ApiException {@code NOT_FOUND} for an unknown gym
     */
    public List<GymRecord> records(UUID gymId) {
        gyms.get(gymId);
        Map<LiftType, RecordHolder> chosen = new EnumMap<>(LiftType.class);
        for (RecordHolder holder : store.recordHolders(gymId, VerificationStatus.UNVERIFIED)) {
            chosen.put(holder.liftType(), holder);
        }
        if (properties.verifiedBoardEnabled()) {
            for (RecordHolder holder : store.recordHolders(gymId, VerificationStatus.VERIFIED)) {
                chosen.put(holder.liftType(), holder);
            }
        }
        List<GymRecord> records = new ArrayList<>();
        for (RecordHolder h : chosen.values()) {
            records.add(new GymRecord(h.liftType(), h.tier(), lifter(h.username(), h.displayName(), h.avatarKey()),
                    h.e1rmKg(), h.weightKg(), h.reps(), h.achievedAt()));
        }
        return records;
    }

    /**
     * Returns the choices for board filters, and whether the Verified tab is on.
     *
     * @return the options
     */
    public BoardOptions options() {
        Map<Division, List<WeightClass>> classes = new EnumMap<>(Division.class);
        for (Division division : Division.values()) {
            classes.put(division, Brackets.weightClasses(division));
        }
        return new BoardOptions(Arrays.asList(AgeGroup.values()), classes, properties.verifiedBoardEnabled());
    }

    private void requireTier(VerificationStatus tier) {
        if (tier == VerificationStatus.VERIFIED && !properties.verifiedBoardEnabled()) {
            throw new ApiException(ErrorCode.NOT_FOUND, "The Verified board is not available yet.");
        }
    }

    private static WeightClass weightClass(Division division, String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        if (division == null) {
            throw invalid("weightClass", "choose a division first; weight classes differ by division");
        }
        return Brackets.weightClass(division, code.strip())
                .orElseThrow(() -> invalid("weightClass", "is not a weight class of this division"));
    }

    private int limit(Integer requested) {
        if (requested == null) {
            return properties.defaultPageSize();
        }
        if (requested < 1 || requested > properties.maxPageSize()) {
            throw invalid("limit", "must be between 1 and " + properties.maxPageSize());
        }
        return requested;
    }

    private static BoardCursor cursor(String encoded) {
        if (encoded == null || encoded.isBlank()) {
            return null;
        }
        try {
            return BoardCursor.decode(encoded);
        } catch (IllegalArgumentException e) {
            throw invalid("cursor", "is not valid");
        }
    }

    private BoardRow rowOrNull(BoardEntry entry, UUID viewerId) {
        return entry == null ? null : row(entry, viewerId);
    }

    private BoardRow row(BoardEntry e, UUID viewerId) {
        return new BoardRow(e.rank(), lifter(e.username(), e.displayName(), e.avatarKey()), e.scoreKg(), e.weightKg(),
                e.reps(), e.parts(), e.ageGroup(), e.weightClass(), e.division(), e.achievedAt(), e.liftId(),
                e.userId().equals(viewerId));
    }

    private Lifter lifter(String username, String displayName, String avatarKey) {
        return new Lifter(username, displayName, mediaUrls.signedUrl(avatarKey));
    }

    private static ApiException invalid(String field, String message) {
        return new ApiException(ErrorCode.VALIDATION_FAILED, "The request was not accepted.",
                List.of(new FieldViolation(field, message)), null);
    }
}
