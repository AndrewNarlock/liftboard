package com.liftboard.progress.domain;

import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.domain.VerificationStatus;
import com.liftboard.progress.domain.ProgressFacts.Moment;
import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Decides every achievement from {@link ProgressFacts} (docs/PLAN.md section 18.4). Plain code
 * with no database, so each rule is tested at its boundary.
 */
public final class AchievementRules {

    /** First places needed at different gyms for Local Legend. */
    static final int LOCAL_LEGEND_GYMS = 3;

    private AchievementRules() {
    }

    /**
     * Works out how far the lifter is toward an achievement.
     *
     * @param achievement the achievement
     * @param facts what is known
     * @return the goal, or empty if the facts it needs were not loaded
     */
    public static Optional<Goal> goal(Achievement achievement, ProgressFacts facts) {
        if (!facts.has(achievement.scope())) {
            return Optional.empty();
        }
        LiftHistory l = facts.lifts();
        ProgressFacts.Social s = facts.social();
        ProgressFacts.Boards b = facts.boards();
        return Optional.of(switch (achievement) {
            case FIRST_REP -> Goal.count(l.count(), 1);
            case BIG_THREE -> Goal.count(l.types().size(), LiftType.values().length);
            case HELLO_GYM -> Goal.count(s.posts(), 1);
            case TRAINING_PARTNER -> Goal.count(s.following(), 1);
            case SPOTTER -> Goal.count(s.friends(), 1);
            case WARMING_UP -> Goal.count(l.count(), 10);
            case REGULAR -> Goal.count(l.count(), 50);
            case IRON_HABIT -> Goal.count(l.count(), 100);
            case GYM_RAT -> Goal.count(l.count(), 250);
            case UNDER_THE_BAR -> Goal.count(l.count(), 500);
            case THOUSAND_CLUB -> Goal.count(l.count(), 1_000);
            case LIFER -> Goal.count(l.count(), 2_500);
            case ON_TRACK -> Goal.count(l.longestWeeklyStreak(), 4);
            case LOCKED_IN -> Goal.count(l.longestWeeklyStreak(), 12);
            case HALF_YEAR_GRIND -> Goal.count(l.longestWeeklyStreak(), 26);
            case YEAR_OF_IRON -> Goal.count(l.longestWeeklyStreak(), 52);
            case COMEBACK -> Goal.done(l.hasComeback());
            case BENCH_1_PLATE, BENCH_2_PLATES, BENCH_3_PLATES, BENCH_4_PLATES, SQUAT_1_PLATE, SQUAT_2_PLATES,
                    SQUAT_3_PLATES, SQUAT_4_PLATES, SQUAT_5_PLATES, DEADLIFT_1_PLATE, DEADLIFT_2_PLATES,
                    DEADLIFT_3_PLATES, DEADLIFT_4_PLATES, DEADLIFT_5_PLATES, DEADLIFT_6_PLATES ->
                    Goal.kg(l.heaviest(achievement.plateLift().orElseThrow(), false), achievement.weightKg().orElseThrow());
            case CLUB_1000, CLUB_1200, CLUB_1500 -> Goal.kg(l.total(), achievement.weightKg().orElseThrow());
            case NEW_BEST -> Goal.count(l.personalBestCount(), 1);
            case ALWAYS_IMPROVING -> Goal.count(l.personalBestCount(), 10);
            case RELENTLESS -> Goal.count(l.personalBestCount(), 50);
            case GYM_HOPPER -> Goal.count(l.gymCount(), 3);
            case ROAD_WARRIOR -> Goal.count(l.gymCount(), 10);
            case OVERTAKER -> Goal.done(b.moments().contains(Moment.PASSED_SOMEONE));
            case PODIUM -> Goal.done(b.moments().contains(Moment.PODIUM) || !b.firstPlaces().isEmpty());
            case NUMBER_ONE -> Goal.done(!b.firstPlaces().isEmpty());
            case TRIPLE_CROWN -> Goal.done(hasTripleCrown(b.firstPlaces()));
            case KING_OF_THE_HILL -> Goal.done(b.heldFirstForThirtyDays());
            case LOCAL_LEGEND -> Goal.count(
                    b.firstPlaces().stream().map(FirstPlace::gymId).distinct().count(), LOCAL_LEGEND_GYMS);
            case CREW -> Goal.count(s.friends(), 5);
            case FOLLOWING -> Goal.count(s.followers(), 10);
            case CROWD_FAVORITE -> Goal.count(s.mostLikesOnOnePost(), 25);
            case CAUGHT_ON_CAMERA -> Goal.count(l.verifiedCount(), 1);
            case VERIFIED_BIG_THREE -> Goal.count(l.verifiedTypes().size(), LiftType.values().length);
            case PROOF -> Goal.count(l.verifiedCount(), 10);
            case VERIFIED_BEST -> Goal.done(l.hasVerifiedPersonalBest());
            case VERIFIED_PODIUM -> Goal.done(b.moments().contains(Moment.VERIFIED_PODIUM)
                    || b.firstPlaces().stream().anyMatch(p -> p.tier() == VerificationStatus.VERIFIED));
            case CHAMPION -> Goal.done(b.firstPlaces().stream().anyMatch(p -> p.tier() == VerificationStatus.VERIFIED));
            case EARLY_BIRD -> Goal.done(l.hasEarlyLift());
            case NIGHT_OWL -> Goal.done(l.hasLateLift());
            case NEW_YEAR -> Goal.done(l.hasNewYearLift());
            case FOUNDING_LIFTER -> Goal.done(facts.foundingLifter());
        });
    }

    /**
     * Lists the achievements the facts earn, leaving out those already earned and, unless they are
     * switched on, the Premium ones.
     *
     * @param facts what is known
     * @param earned the achievements the lifter already has
     * @param premiumEnabled whether Premium achievements can be earned yet (Phase 7)
     * @return the new achievements, in list order
     */
    public static List<Achievement> newlyEarned(ProgressFacts facts, Set<Achievement> earned, boolean premiumEnabled) {
        return EnumSet.allOf(Achievement.class).stream()
                .filter(a -> !earned.contains(a))
                .filter(a -> premiumEnabled || !a.premium())
                .filter(a -> goal(a, facts).map(Goal::reached).orElse(false))
                .toList();
    }

    /**
     * Returns whether a plate or total club was reached with verified lifts alone, so its badge
     * shows the green check.
     *
     * @param achievement the achievement
     * @param lifts the lifter's lifts
     * @return {@code true} for a plate club whose weight a verified lift reached; {@code false} for
     *     everything else
     */
    public static boolean verifiedBy(Achievement achievement, LiftHistory lifts) {
        Optional<LiftType> lift = achievement.plateLift();
        Optional<BigDecimal> weight = achievement.weightKg();
        if (lift.isEmpty() || weight.isEmpty()) {
            return false;
        }
        return lifts.heaviest(lift.get(), true).compareTo(weight.get()) >= 0;
    }

    private static boolean hasTripleCrown(List<FirstPlace> places) {
        Map<String, Set<LiftType>> byBoard = new HashMap<>();
        for (FirstPlace place : places) {
            UUID gym = place.gymId();
            byBoard.computeIfAbsent(gym + "/" + place.tier(), unused -> EnumSet.noneOf(LiftType.class))
                    .add(place.liftType());
        }
        return byBoard.values().stream().anyMatch(lifts -> lifts.size() == LiftType.values().length);
    }
}
