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
import com.liftboard.leaderboard.service.LeaderboardViews.RankChange;
import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.domain.VerificationStatus;
import com.liftboard.media.service.MediaUrls;
import com.liftboard.users.domain.AgePolicy;
import com.liftboard.users.domain.Division;
import com.liftboard.users.service.ProfileService;
import com.liftboard.users.service.ProfileViews.LifterFacts;
import com.liftboard.users.service.RelationshipService;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
    private final RelationshipService relationships;
    private final MediaUrls mediaUrls;
    private final LeaderboardProperties properties;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param store where rankings come from
     * @param gyms checks that the gym exists
     * @param profiles the caller's bracket, for "Beat this"
     * @param relationships blocks, so a blocked lifter's row cannot be opened
     * @param mediaUrls signs avatar URLs
     * @param properties page sizes and the Verified-board flag
     * @param clock the application clock
     */
    public LeaderboardService(LeaderboardStore store, GymMapService gyms, ProfileService profiles,
            RelationshipService relationships, MediaUrls mediaUrls, LeaderboardProperties properties, Clock clock) {
        this.store = store;
        this.gyms = gyms;
        this.profiles = profiles;
        this.relationships = relationships;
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
        int limit = limit(request.limit());
        BoardCursor after = cursor(request.cursor());
        BoardQuery query = query(viewerId, request, bracket(viewerId, request));
        BoardPage page = store.page(query, after, limit);
        Set<UUID> blocked = relationships.blockedEitherWay(viewerId,
                page.entries().stream().map(BoardEntry::userId).toList());
        BoardRow viewer = rowOrNull(page.viewer(), viewerId, blocked);
        return new BoardView(request.board(), request.tier(),
                page.entries().stream().map(e -> row(e, viewerId, blocked)).toList(),
                page.next() == null ? null : page.next().encode(), viewer);
    }

    /**
     * Works out where the caller stands on the board they are looking at, with the same filters,
     * and what they need to take first place on it. The request's cursor and limit are ignored.
     *
     * @param viewerId the caller
     * @param request the board and its filters, as for {@link #board}
     * @return the card
     * @throws ApiException {@code NOT_FOUND} for an unknown gym or a tier that is switched off;
     *     {@code VALIDATION_FAILED} for a bad filter
     */
    public BeatThisView beatThis(UUID viewerId, BoardRequest request) {
        gyms.get(request.gymId());
        requireTier(request.tier());
        Bracket bracket = bracket(viewerId, request);
        BoardQuery query = query(viewerId, request, bracket);
        BeatThis card = BeatThis.of(request.board(), store.leaderExcluding(query, viewerId).orElse(null),
                store.entryOf(query, viewerId).orElse(null));
        Set<UUID> blocked = card.leader() == null ? Set.of()
                : relationships.blockedEitherWay(viewerId, List.of(card.leader().userId()));
        return new BeatThisView(request.board(), bracket, rowOrNull(card.leader(), viewerId, blocked),
                rowOrNull(card.you(), viewerId, blocked), card.youLead(), card.gapKg(), card.targets());
    }

    /**
     * Works out the bracket filters of a request: the caller's own bracket for "my bracket"
     * (their division, age group today and weight class at their latest body weight), otherwise
     * the filters as asked. No division means the open board, which includes everyone.
     */
    private Bracket bracket(UUID viewerId, BoardRequest request) {
        if (request.myBracket()) {
            LifterFacts facts = profiles.lifterFacts(viewerId);
            Division division = facts.division();
            AgeGroup ageGroup = Brackets.ageGroup(AgePolicy.ageOn(facts.birthDate(),
                    LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC)));
            WeightClass weightClass = facts.bodyWeightKg() == null ? null
                    : Brackets.weightClass(division, facts.bodyWeightKg());
            return new Bracket(division, ageGroup, weightClass, true);
        }
        Division division = request.division() == null ? Division.OPEN : request.division();
        return new Bracket(division, request.ageGroup(), weightClass(division, request.weightClass()), false);
    }

    private BoardQuery query(UUID viewerId, BoardRequest request, Bracket bracket) {
        Instant since = request.range().since(clock.instant()).orElse(null);
        return new BoardQuery(request.gymId(), request.board(), request.tier(), bracket.division(),
                bracket.ageGroup(), bracket.weightClass(), since, request.singlesOnly(), viewerId);
    }

    /**
     * Returns who holds first place for each lift at a gym. With the Verified board on, a lift's
     * verified record is shown, falling back to its unverified record (labeled by tier) when it has
     * no verified one (docs/PLAN.md section 13.10).
     *
     * @param viewerId the caller; record holders in a block with them cannot be opened
     * @param gymId the gym
     * @return at most one record per lift, in lift order
     * @throws ApiException {@code NOT_FOUND} for an unknown gym
     */
    public List<GymRecord> records(UUID viewerId, UUID gymId) {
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
        Set<UUID> blocked = relationships.blockedEitherWay(viewerId,
                chosen.values().stream().map(RecordHolder::userId).toList());
        List<GymRecord> records = new ArrayList<>();
        for (RecordHolder h : chosen.values()) {
            records.add(new GymRecord(h.liftType(), h.tier(),
                    lifter(h.username(), h.displayName(), h.avatarKey(), !blocked.contains(h.userId())),
                    h.e1rmKg(), h.weightKg(), h.reps(), h.achievedAt()));
        }
        return records;
    }

    /**
     * Works out where one of a lifter's lifts put them on its gym's all-time board (every division,
     * every age and weight), for a record post: their rank without the lift, and with it.
     *
     * @param lifterId the lifter
     * @param gymId the gym
     * @param liftType the lift
     * @param tier the board the lift is on
     * @param liftId the lift
     * @return both ranks; {@code null} where the lifter has no row (first lift there, or hidden from boards)
     */
    public RankChange rankChange(UUID lifterId, UUID gymId, LiftType liftType, VerificationStatus tier, UUID liftId) {
        BoardQuery query = BoardQuery.unfiltered(gymId, BoardType.of(liftType), tier, lifterId);
        Integer newRank = store.entryOf(query, lifterId).map(e -> (int) e.rank()).orElse(null);
        Integer oldRank = newRank == null ? null
                : store.entryWithout(query, lifterId, liftId).map(e -> (int) e.rank()).orElse(null);
        return new RankChange(oldRank, newRank);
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

    private BoardRow rowOrNull(BoardEntry entry, UUID viewerId, Set<UUID> blocked) {
        return entry == null ? null : row(entry, viewerId, blocked);
    }

    private BoardRow row(BoardEntry e, UUID viewerId, Set<UUID> blocked) {
        return new BoardRow(e.rank(),
                lifter(e.username(), e.displayName(), e.avatarKey(), !blocked.contains(e.userId())), e.scoreKg(),
                e.weightKg(), e.reps(), e.e1rmKg(), e.parts(), e.ageGroup(), e.weightClass(), e.division(), e.achievedAt(), e.liftId(),
                e.userId().equals(viewerId));
    }

    private Lifter lifter(String username, String displayName, String avatarKey, boolean canOpenProfile) {
        return new Lifter(username, displayName, mediaUrls.signedUrl(avatarKey), canOpenProfile);
    }

    private static ApiException invalid(String field, String message) {
        return new ApiException(ErrorCode.VALIDATION_FAILED, "The request was not accepted.",
                List.of(new FieldViolation(field, message)), null);
    }
}
