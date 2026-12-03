package com.liftboard.leaderboard.service;

import com.liftboard.common.error.ApiException;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.gyms.service.GymMapService;
import com.liftboard.leaderboard.domain.HeldRecord;
import com.liftboard.leaderboard.domain.LeaderboardStore;
import com.liftboard.leaderboard.service.LeaderboardViews.BestView;
import com.liftboard.leaderboard.service.LeaderboardViews.HeldRecordView;
import com.liftboard.leaderboard.service.LeaderboardViews.LifterStats;
import com.liftboard.lifts.domain.LiftBest;
import com.liftboard.lifts.domain.VerificationStatus;
import com.liftboard.lifts.service.LiftStatsService;
import com.liftboard.lifts.service.LiftViews.LiftStats;
import com.liftboard.users.service.ProfileService;
import com.liftboard.users.service.ProfileViews.ActivityAccess;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A lifter's stats for their profile (docs/PLAN.md section 5.1): best of each lift on each board,
 * a progress chart per lift, and the gyms where they hold records.
 */
@Service
@Transactional(readOnly = true)
public class LifterStatsService {

    private final ProfileService profiles;
    private final LiftStatsService liftStats;
    private final LeaderboardStore store;
    private final GymMapService gyms;
    private final LeaderboardProperties properties;

    /**
     * Creates the service.
     *
     * @param profiles who may see whose stats
     * @param liftStats bests and progress
     * @param store records held
     * @param gyms gym names
     * @param properties the Verified-board flag
     */
    public LifterStatsService(ProfileService profiles, LiftStatsService liftStats, LeaderboardStore store,
            GymMapService gyms, LeaderboardProperties properties) {
        this.profiles = profiles;
        this.liftStats = liftStats;
        this.store = store;
        this.gyms = gyms;
        this.properties = properties;
    }

    /**
     * Collects a lifter's stats, if the caller may see them.
     *
     * @param viewerId the caller
     * @param username whose stats
     * @return the stats
     * @throws ApiException {@code NOT_FOUND} for an unknown user; {@code FORBIDDEN} for a private profile
     */
    public LifterStats stats(UUID viewerId, String username) {
        ActivityAccess access = profiles.activityAccess(viewerId, username);
        if (!access.visible()) {
            throw new ApiException(ErrorCode.FORBIDDEN, "This profile is private.");
        }
        LiftStats stats = liftStats.statsFor(access.userId());
        List<LiftBest> bests = stats.bests().stream().filter(b -> shown(b.tier())).toList();
        List<HeldRecord> held = store.recordsHeldBy(access.userId()).stream().filter(r -> shown(r.tier())).toList();
        Set<UUID> gymIds = new HashSet<>();
        bests.forEach(b -> gymIds.add(b.gymId()));
        held.forEach(r -> gymIds.add(r.gymId()));
        Map<UUID, String> names = gyms.names(gymIds);
        return new LifterStats(access.username(),
                bests.stream().map(b -> new BestView(b, names.get(b.gymId()))).toList(),
                stats.progress(),
                held.stream().map(r -> new HeldRecordView(r.gymId(), names.get(r.gymId()), r.liftType(), r.tier(),
                        r.weightKg(), r.reps(), r.achievedAt())).toList());
    }

    private boolean shown(VerificationStatus tier) {
        return tier == VerificationStatus.UNVERIFIED || properties.verifiedBoardEnabled();
    }
}
