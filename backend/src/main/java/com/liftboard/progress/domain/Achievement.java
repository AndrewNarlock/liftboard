package com.liftboard.progress.domain;

import static com.liftboard.progress.domain.AchievementCategory.BOARDS;
import static com.liftboard.progress.domain.AchievementCategory.GETTING_STARTED;
import static com.liftboard.progress.domain.AchievementCategory.PREMIUM;
import static com.liftboard.progress.domain.AchievementCategory.SECRET;
import static com.liftboard.progress.domain.AchievementCategory.SHOWING_UP;
import static com.liftboard.progress.domain.AchievementCategory.SOCIAL;
import static com.liftboard.progress.domain.AchievementCategory.STREAKS;
import static com.liftboard.progress.domain.AchievementCategory.STRENGTH;
import static com.liftboard.progress.domain.BadgeTier.BRONZE;
import static com.liftboard.progress.domain.BadgeTier.GOLD;
import static com.liftboard.progress.domain.BadgeTier.PLATINUM;
import static com.liftboard.progress.domain.BadgeTier.SILVER;

import com.liftboard.lifts.domain.LiftType;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * Every achievement, in the order the achievements page lists them (docs/PLAN.md section 18.4,
 * approved 2026-12-06). Each one has a badge. Stored by {@link #key()}, so a constant can be
 * reordered or renamed in code as long as its key stays.
 *
 * <p>Plate clubs assume a 20 kg bar with 20 kg plates (60, 100, 140, 180, 220 and 260 kg); the
 * same weights in pounds (135, 225, 315 and so on) convert to slightly more, so they count too.
 * Totals are set a little under the pound figure (453.5 kg for 1,000 lb), because three weights
 * logged in pounds are each rounded to 0.01 kg.
 */
public enum Achievement {
    FIRST_REP("First Rep", "Log your first lift", GETTING_STARTED, BRONZE, 100, Scope.LIFTS),
    BIG_THREE("The Big Three", "Log a squat, a bench press and a deadlift", GETTING_STARTED, BRONZE, 150, Scope.LIFTS),
    HELLO_GYM("Hello, Gym", "Write your first post", GETTING_STARTED, BRONZE, 50, Scope.SOCIAL),
    TRAINING_PARTNER("Training Partner", "Follow someone", GETTING_STARTED, BRONZE, 50, Scope.SOCIAL),
    SPOTTER("Spotter", "Make your first friend: you follow each other", GETTING_STARTED, BRONZE, 100, Scope.SOCIAL),

    WARMING_UP("Warming Up", "Log 10 lifts", SHOWING_UP, BRONZE, 150, Scope.LIFTS),
    REGULAR("Regular", "Log 50 lifts", SHOWING_UP, BRONZE, 300, Scope.LIFTS),
    IRON_HABIT("Iron Habit", "Log 100 lifts", SHOWING_UP, SILVER, 500, Scope.LIFTS),
    GYM_RAT("Gym Rat", "Log 250 lifts", SHOWING_UP, SILVER, 1_000, Scope.LIFTS),
    UNDER_THE_BAR("Under the Bar", "Log 500 lifts", SHOWING_UP, GOLD, 2_000, Scope.LIFTS),
    THOUSAND_CLUB("Thousand Club", "Log 1,000 lifts", SHOWING_UP, GOLD, 4_000, Scope.LIFTS),
    LIFER("Lifer", "Log 2,500 lifts", SHOWING_UP, PLATINUM, 8_000, Scope.LIFTS),

    ON_TRACK("On Track", "Lift on 2 or more days a week, 4 weeks in a row", STREAKS, BRONZE, 300, Scope.LIFTS),
    LOCKED_IN("Locked In", "Lift on 2 or more days a week, 12 weeks in a row", STREAKS, SILVER, 1_000, Scope.LIFTS),
    HALF_YEAR_GRIND("Half-Year Grind", "Lift on 2 or more days a week, 26 weeks in a row", STREAKS, GOLD, 2_500,
            Scope.LIFTS),
    YEAR_OF_IRON("Year of Iron", "Lift on 2 or more days a week, 52 weeks in a row", STREAKS, PLATINUM, 6_000,
            Scope.LIFTS),
    COMEBACK("Comeback", "Log a lift after 30 or more days away", STREAKS, BRONZE, 150, Scope.LIFTS),

    BENCH_1_PLATE("Bench: 1 Plate", "Bench press 60 kg (135 lb)", STRENGTH, BRONZE, 100, LiftType.BENCH, "60"),
    BENCH_2_PLATES("Bench: 2 Plates", "Bench press 100 kg (225 lb)", STRENGTH, SILVER, 300, LiftType.BENCH, "100"),
    BENCH_3_PLATES("Bench: 3 Plates", "Bench press 140 kg (315 lb)", STRENGTH, GOLD, 750, LiftType.BENCH, "140"),
    BENCH_4_PLATES("Bench: 4 Plates", "Bench press 180 kg (405 lb)", STRENGTH, PLATINUM, 1_500, LiftType.BENCH, "180"),
    SQUAT_1_PLATE("Squat: 1 Plate", "Squat 60 kg (135 lb)", STRENGTH, BRONZE, 100, LiftType.SQUAT, "60"),
    SQUAT_2_PLATES("Squat: 2 Plates", "Squat 100 kg (225 lb)", STRENGTH, SILVER, 300, LiftType.SQUAT, "100"),
    SQUAT_3_PLATES("Squat: 3 Plates", "Squat 140 kg (315 lb)", STRENGTH, GOLD, 750, LiftType.SQUAT, "140"),
    SQUAT_4_PLATES("Squat: 4 Plates", "Squat 180 kg (405 lb)", STRENGTH, PLATINUM, 1_500, LiftType.SQUAT, "180"),
    SQUAT_5_PLATES("Squat: 5 Plates", "Squat 220 kg (495 lb)", STRENGTH, PLATINUM, 2_500, LiftType.SQUAT, "220"),
    DEADLIFT_1_PLATE("Deadlift: 1 Plate", "Deadlift 60 kg (135 lb)", STRENGTH, BRONZE, 100, LiftType.DEADLIFT, "60"),
    DEADLIFT_2_PLATES("Deadlift: 2 Plates", "Deadlift 100 kg (225 lb)", STRENGTH, SILVER, 300, LiftType.DEADLIFT,
            "100"),
    DEADLIFT_3_PLATES("Deadlift: 3 Plates", "Deadlift 140 kg (315 lb)", STRENGTH, GOLD, 750, LiftType.DEADLIFT, "140"),
    DEADLIFT_4_PLATES("Deadlift: 4 Plates", "Deadlift 180 kg (405 lb)", STRENGTH, PLATINUM, 1_500, LiftType.DEADLIFT,
            "180"),
    DEADLIFT_5_PLATES("Deadlift: 5 Plates", "Deadlift 220 kg (495 lb)", STRENGTH, PLATINUM, 2_500, LiftType.DEADLIFT,
            "220"),
    DEADLIFT_6_PLATES("Deadlift: 6 Plates", "Deadlift 260 kg (585 lb)", STRENGTH, PLATINUM, 4_000, LiftType.DEADLIFT,
            "260"),
    CLUB_1000("1,000 lb Club", "A total of 1,000 lb (454 kg): your heaviest squat, bench press and deadlift added up",
            STRENGTH, GOLD, 2_000, null, "453.5"),
    CLUB_1200("1,200 lb Club", "A total of 1,200 lb (544 kg)", STRENGTH, PLATINUM, 3_000, null, "544.2"),
    CLUB_1500("1,500 lb Club", "A total of 1,500 lb (680 kg)", STRENGTH, PLATINUM, 5_000, null, "680.3"),
    NEW_BEST("New Best", "Beat your heaviest lift for the first time", STRENGTH, BRONZE, 100, Scope.LIFTS),
    ALWAYS_IMPROVING("Always Improving", "Set 10 personal bests", STRENGTH, SILVER, 500, Scope.LIFTS),
    RELENTLESS("Relentless", "Set 50 personal bests", STRENGTH, GOLD, 2_000, Scope.LIFTS),

    GYM_HOPPER("Gym Hopper", "Lift at 3 different gyms", BOARDS, BRONZE, 200, Scope.LIFTS),
    ROAD_WARRIOR("Road Warrior", "Lift at 10 different gyms", BOARDS, SILVER, 1_000, Scope.LIFTS),
    OVERTAKER("Overtaker", "Pass someone on a gym board", BOARDS, BRONZE, 150, Scope.BOARDS),
    PODIUM("Podium", "Reach the top 3 of a gym's all-time board", BOARDS, SILVER, 300, Scope.BOARDS),
    NUMBER_ONE("Number One", "Take first place on a gym's board", BOARDS, GOLD, 750, Scope.BOARDS),
    TRIPLE_CROWN("Triple Crown", "Hold first place in squat, bench press and deadlift at one gym at the same time",
            BOARDS, PLATINUM, 2_500, Scope.BOARDS),
    KING_OF_THE_HILL("King of the Hill", "Hold a first place for 30 days in a row", BOARDS, PLATINUM, 2_000,
            Scope.BOARDS),
    LOCAL_LEGEND("Local Legend", "Hold first place at 3 different gyms at the same time", BOARDS, PLATINUM, 3_000,
            Scope.BOARDS),

    CREW("Crew", "Have 5 friends", SOCIAL, SILVER, 300, Scope.SOCIAL),
    FOLLOWING("Following", "Have 10 followers", SOCIAL, SILVER, 300, Scope.SOCIAL),
    CROWD_FAVORITE("Crowd Favorite", "Get 25 likes on one post", SOCIAL, GOLD, 500, Scope.SOCIAL),

    CAUGHT_ON_CAMERA("Caught on Camera", "Get your first lift verified", PREMIUM, SILVER, 500, Scope.LIFTS),
    VERIFIED_BIG_THREE("Verified Big Three", "Get a squat, a bench press and a deadlift verified", PREMIUM, GOLD, 1_000,
            Scope.LIFTS),
    PROOF("Proof", "Get 10 lifts verified", PREMIUM, GOLD, 1_500, Scope.LIFTS),
    VERIFIED_BEST("Verified Best", "Get a personal best verified", PREMIUM, SILVER, 300, Scope.LIFTS),
    VERIFIED_PODIUM("Verified Podium", "Reach the top 3 of a Verified board", PREMIUM, GOLD, 1_500, Scope.BOARDS),
    CHAMPION("Champion", "Take first place on a Verified board", PREMIUM, PLATINUM, 3_000, Scope.BOARDS),

    EARLY_BIRD("Early Bird", "Log a lift before 6 a.m.", SECRET, BRONZE, 100, Scope.LIFTS),
    NIGHT_OWL("Night Owl", "Log a lift after 10 p.m.", SECRET, BRONZE, 100, Scope.LIFTS),
    NEW_YEAR("New Year, Same Me", "Log a lift on January 1", SECRET, SILVER, 200, Scope.LIFTS),
    FOUNDING_LIFTER("Founding Lifter", "Sign up in the first 90 days after launch", SECRET, GOLD, 500, Scope.ACCOUNT);

    /** Which facts an achievement is decided from, so an event only checks the ones it can change. */
    public enum Scope {
        /** The lifter's lifts. */
        LIFTS,
        /** Follows, posts and likes. */
        SOCIAL,
        /** First places and moments on gym boards. */
        BOARDS,
        /** The account itself. */
        ACCOUNT
    }

    private final String title;
    private final String description;
    private final AchievementCategory category;
    private final BadgeTier tier;
    private final int xp;
    private final Scope scope;
    private final LiftType plateLift;
    private final BigDecimal weightKg;

    Achievement(String title, String description, AchievementCategory category, BadgeTier tier, int xp, Scope scope) {
        this(title, description, category, tier, xp, scope, null, null);
    }

    Achievement(String title, String description, AchievementCategory category, BadgeTier tier, int xp,
            LiftType plateLift, String weightKg) {
        this(title, description, category, tier, xp, Scope.LIFTS, plateLift, new BigDecimal(weightKg));
    }

    Achievement(String title, String description, AchievementCategory category, BadgeTier tier, int xp, Scope scope,
            LiftType plateLift, BigDecimal weightKg) {
        this.title = title;
        this.description = description;
        this.category = category;
        this.tier = tier;
        this.xp = xp;
        this.scope = scope;
        this.plateLift = plateLift;
        this.weightKg = weightKg;
    }

    /** @return the stored and API name, such as {@code first_rep} */
    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** @return the badge's name, such as "First Rep" */
    public String title() {
        return title;
    }

    /** @return how to earn it */
    public String description() {
        return description;
    }

    /** @return the section of the achievements page */
    public AchievementCategory category() {
        return category;
    }

    /** @return the badge's frame */
    public BadgeTier tier() {
        return tier;
    }

    /** @return the XP it gives */
    public int xp() {
        return xp;
    }

    /** @return which facts decide it */
    public Scope scope() {
        return scope;
    }

    /** @return {@code true} if only a verified lift (Premium) can earn it */
    public boolean premium() {
        return category == PREMIUM;
    }

    /** @return {@code true} if it is hidden until earned */
    public boolean secret() {
        return category == SECRET;
    }

    /**
     * Returns the weight a strength achievement needs.
     *
     * @return kilograms on the bar for a plate club or the total for a total club; empty otherwise
     */
    public Optional<BigDecimal> weightKg() {
        return Optional.ofNullable(weightKg);
    }

    /**
     * Returns the lift a plate club is for.
     *
     * @return the lift; empty for totals and every other achievement
     */
    public Optional<LiftType> plateLift() {
        return Optional.ofNullable(plateLift);
    }

    /**
     * Finds an achievement by its key.
     *
     * @param key such as {@code first_rep}
     * @return the achievement, or empty for an unknown key
     */
    public static Optional<Achievement> byKey(String key) {
        if (key == null) {
            return Optional.empty();
        }
        return Arrays.stream(values()).filter(a -> a.key().equals(key)).findFirst();
    }
}
