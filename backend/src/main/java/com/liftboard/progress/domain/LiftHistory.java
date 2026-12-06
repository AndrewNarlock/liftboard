package com.liftboard.progress.domain;

import com.liftboard.lifts.domain.LiftType;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Everything progress works out from a lifter's lifts, in their own time zone (docs/PLAN.md
 * section 18): local days, personal bests, plate bests, the total, weekly streaks, comebacks and the
 * time-of-day secrets. Pure code, so every rule is a unit test.
 *
 * <p>A personal best is a lift heavier than every earlier lift of the same type, or as heavy as the
 * heaviest with more reps (the board order, docs/adr/0020). The first lift of a type is not a
 * personal best, because there was nothing to beat.
 */
public final class LiftHistory {

    /** How long away counts as a comeback. */
    public static final Duration COMEBACK_GAP = Duration.ofDays(30);
    /** Lifting days a week needs for the week to count toward a streak. */
    public static final int STREAK_DAYS_PER_WEEK = 2;
    /** Lifts before this local time count for Early Bird. */
    public static final LocalTime EARLY_BIRD_BEFORE = LocalTime.of(6, 0);
    /** Lifts at or after this local time count for Night Owl. */
    public static final LocalTime NIGHT_OWL_FROM = LocalTime.of(22, 0);

    private static final Comparator<LiftRecord> ORDER = Comparator.comparing(LiftRecord::performedAt)
            .thenComparing(LiftRecord::createdAt)
            .thenComparing(LiftRecord::id);

    private final List<LiftRecord> lifts;
    private final ZoneId zone;
    private final Set<UUID> personalBests;

    /**
     * Builds the history.
     *
     * @param lifts the lifter's lifts, in any order
     * @param zone the lifter's time zone
     */
    public LiftHistory(List<LiftRecord> lifts, ZoneId zone) {
        this.zone = Objects.requireNonNull(zone, "zone");
        List<LiftRecord> sorted = new ArrayList<>(Objects.requireNonNull(lifts, "lifts"));
        sorted.sort(ORDER);
        this.lifts = List.copyOf(sorted);
        this.personalBests = findPersonalBests(this.lifts);
    }

    private static Set<UUID> findPersonalBests(List<LiftRecord> ordered) {
        Map<LiftType, LiftRecord> best = new EnumMap<>(LiftType.class);
        Set<UUID> found = new LinkedHashSet<>();
        for (LiftRecord lift : ordered) {
            LiftRecord previous = best.get(lift.liftType());
            if (previous == null) {
                best.put(lift.liftType(), lift);
                continue;
            }
            int byWeight = lift.weightKg().compareTo(previous.weightKg());
            if (byWeight > 0 || (byWeight == 0 && lift.reps() > previous.reps())) {
                best.put(lift.liftType(), lift);
                found.add(lift.id());
            }
        }
        return found;
    }

    /** @return the lifts, oldest first */
    public List<LiftRecord> lifts() {
        return lifts;
    }

    /** @return the lifter's time zone */
    public ZoneId zone() {
        return zone;
    }

    /** @return how many lifts there are */
    public int count() {
        return lifts.size();
    }

    /**
     * Returns the lifter's local date of a lift.
     *
     * @param lift the lift
     * @return the date in the lifter's time zone
     */
    public LocalDate localDate(LiftRecord lift) {
        return lift.performedAt().atZone(zone).toLocalDate();
    }

    /** @return the lift types logged at least once */
    public Set<LiftType> types() {
        Set<LiftType> types = EnumSet.noneOf(LiftType.class);
        lifts.forEach(l -> types.add(l.liftType()));
        return types;
    }

    /** @return the lift types with at least one verified lift */
    public Set<LiftType> verifiedTypes() {
        Set<LiftType> types = EnumSet.noneOf(LiftType.class);
        lifts.stream().filter(LiftRecord::verified).forEach(l -> types.add(l.liftType()));
        return types;
    }

    /** @return how many different gyms the lifter has lifted at */
    public int gymCount() {
        Set<UUID> gyms = new HashSet<>();
        lifts.forEach(l -> gyms.add(l.gymId()));
        return gyms.size();
    }

    /** @return how many verified lifts there are */
    public int verifiedCount() {
        return (int) lifts.stream().filter(LiftRecord::verified).count();
    }

    /**
     * Returns the heaviest weight lifted for a lift type.
     *
     * @param type the lift
     * @param verifiedOnly only count verified lifts
     * @return kilograms, or zero if there is none
     */
    public BigDecimal heaviest(LiftType type, boolean verifiedOnly) {
        return lifts.stream()
                .filter(l -> l.liftType() == type && (!verifiedOnly || l.verified()))
                .map(LiftRecord::weightKg)
                .max(Comparator.naturalOrder())
                .orElse(BigDecimal.ZERO);
    }

    /**
     * Returns the total: the heaviest squat, bench press and deadlift added up.
     *
     * @return kilograms, or zero unless all three lifts have been logged
     */
    public BigDecimal total() {
        if (!types().containsAll(EnumSet.allOf(LiftType.class))) {
            return BigDecimal.ZERO;
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (LiftType type : LiftType.values()) {
            sum = sum.add(heaviest(type, false));
        }
        return sum;
    }

    /**
     * Returns whether a lift was a personal best when it was lifted.
     *
     * @param liftId the lift
     * @return {@code true} if it beat every earlier lift of its type
     */
    public boolean isPersonalBest(UUID liftId) {
        return personalBests.contains(liftId);
    }

    /** @return how many personal bests there are */
    public int personalBestCount() {
        return personalBests.size();
    }

    /** @return {@code true} if a personal best was verified */
    public boolean hasVerifiedPersonalBest() {
        return lifts.stream().anyMatch(l -> l.verified() && personalBests.contains(l.id()));
    }

    /**
     * Returns the longest run of weeks in a row with lifts on at least
     * {@value #STREAK_DAYS_PER_WEEK} different days. Weeks run Monday to Sunday in the lifter's time
     * zone.
     *
     * @return the number of weeks; 0 if no week counted
     */
    public int longestWeeklyStreak() {
        Map<LocalDate, Set<LocalDate>> daysByWeek = new TreeMap<>();
        for (LiftRecord lift : lifts) {
            LocalDate day = localDate(lift);
            LocalDate week = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            daysByWeek.computeIfAbsent(week, unused -> new HashSet<>()).add(day);
        }
        TreeSet<LocalDate> counted = new TreeSet<>();
        daysByWeek.forEach((week, days) -> {
            if (days.size() >= STREAK_DAYS_PER_WEEK) {
                counted.add(week);
            }
        });
        int longest = 0;
        int run = 0;
        LocalDate previous = null;
        for (LocalDate week : counted) {
            run = previous != null && previous.plusWeeks(1).equals(week) ? run + 1 : 1;
            longest = Math.max(longest, run);
            previous = week;
        }
        return longest;
    }

    /** @return {@code true} if the lifter ever came back after {@link #COMEBACK_GAP} or more away */
    public boolean hasComeback() {
        for (int i = 1; i < lifts.size(); i++) {
            Duration gap = Duration.between(lifts.get(i - 1).performedAt(), lifts.get(i).performedAt());
            if (gap.compareTo(COMEBACK_GAP) >= 0) {
                return true;
            }
        }
        return false;
    }

    /** @return {@code true} if a lift was logged before 6 a.m. local time */
    public boolean hasEarlyLift() {
        return lifts.stream().anyMatch(l -> l.performedAt().atZone(zone).toLocalTime().isBefore(EARLY_BIRD_BEFORE));
    }

    /** @return {@code true} if a lift was logged at or after 10 p.m. local time */
    public boolean hasLateLift() {
        return lifts.stream().anyMatch(l -> !l.performedAt().atZone(zone).toLocalTime().isBefore(NIGHT_OWL_FROM));
    }

    /** @return {@code true} if a lift was logged on January 1, local time */
    public boolean hasNewYearLift() {
        return lifts.stream().map(this::localDate).anyMatch(d -> d.getMonthValue() == 1 && d.getDayOfMonth() == 1);
    }

    /**
     * Returns the lift saved most recently, for linking a new achievement to the lift that earned it.
     *
     * @return the newest lift, or empty if there are none
     */
    public Optional<LiftRecord> newest() {
        return lifts.stream().max(Comparator.comparing(LiftRecord::createdAt).thenComparing(LiftRecord::id));
    }
}
