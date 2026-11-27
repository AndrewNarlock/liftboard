package com.liftboard.lifts.service;

import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.domain.ProgressPoint;
import com.liftboard.lifts.repository.LiftQueries;
import com.liftboard.lifts.service.LiftViews.LiftStats;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A lifter's personal stats: the best of each lift and a progress chart per lift. Callers decide
 * who may see them; this service does no access checks.
 */
@Service
public class LiftStatsService {

    /** How far back the progress chart goes. */
    static final Duration PROGRESS_WINDOW = Duration.ofDays(365);
    /** The most points per lift, keeping the most recent. */
    static final int MAX_POINTS_PER_LIFT = 60;

    private final LiftQueries queries;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param queries lift stats queries
     * @param clock the application clock
     */
    public LiftStatsService(LiftQueries queries, Clock clock) {
        this.queries = queries;
        this.clock = clock;
    }

    /**
     * Collects a lifter's stats.
     *
     * @param userId the lifter
     * @return bests and progress
     */
    @Transactional(readOnly = true)
    public LiftStats statsFor(UUID userId) {
        List<ProgressPoint> all = queries.progress(userId, clock.instant().minus(PROGRESS_WINDOW));
        Map<LiftType, List<ProgressPoint>> byLift = new EnumMap<>(LiftType.class);
        for (ProgressPoint point : all) {
            byLift.computeIfAbsent(point.liftType(), unused -> new ArrayList<>()).add(point);
        }
        List<ProgressPoint> trimmed = new ArrayList<>();
        for (List<ProgressPoint> points : byLift.values()) {
            trimmed.addAll(points.subList(Math.max(0, points.size() - MAX_POINTS_PER_LIFT), points.size()));
        }
        return new LiftStats(queries.bests(userId), trimmed);
    }
}
