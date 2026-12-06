package com.liftboard.progress.domain;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Works out which XP entries to add and which to take back (docs/PLAN.md section 18.3,
 * docs/adr/0021). Pure code: the caller loads the lifter's lifts and live entries, and saves the
 * result.
 *
 * <p>Lift XP is reconciled with the lifts that exist: each lift without an entry gets one if its
 * local day still has room, and an entry whose lift is gone is taken back. Running it twice changes
 * nothing, which is also how existing accounts are backfilled.
 */
public final class XpPlanner {

    private XpPlanner() {
    }

    /**
     * What to change in the ledger.
     *
     * @param grants new entries
     * @param reversals live entries to take back
     */
    public record Plan(List<XpEntry> grants, List<XpEntry> reversals) {

        /** Copies the lists. */
        public Plan {
            grants = List.copyOf(grants);
            reversals = List.copyOf(reversals);
        }
    }

    /**
     * Reconciles lift XP with the lifter's lifts.
     *
     * @param history the lifter's lifts
     * @param live the lifter's entries that have not been taken back
     * @param amounts the XP amounts and limits
     * @param verifiedXp whether approved videos pay XP yet (Phase 7)
     * @return the entries to add and to take back
     */
    public static Plan forLifts(LiftHistory history, List<XpEntry> live, XpAmounts amounts, boolean verifiedXp) {
        Objects.requireNonNull(history, "history");
        Objects.requireNonNull(amounts, "amounts");
        Set<UUID> liftIds = new HashSet<>();
        history.lifts().forEach(l -> liftIds.add(l.id()));

        List<XpEntry> reversals = new ArrayList<>();
        List<XpEntry> kept = new ArrayList<>();
        for (XpEntry entry : live) {
            boolean liftGone = entry.liftId() != null && !liftIds.contains(entry.liftId());
            if (liftGone && entry.source() != XpSource.ACHIEVEMENT) {
                reversals.add(entry);
            } else {
                kept.add(entry);
            }
        }

        Set<UUID> paidLifts = new HashSet<>();
        Map<LocalDate, Integer> paidPerDay = new HashMap<>();
        Set<LocalDate> daysWithBonus = new HashSet<>();
        Set<UUID> paidBests = new HashSet<>();
        Set<String> bestKeys = new HashSet<>();
        Set<UUID> paidVerified = new HashSet<>();
        for (XpEntry entry : kept) {
            switch (entry.source()) {
                case LIFT -> {
                    paidLifts.add(entry.liftId());
                    paidPerDay.merge(entry.localDate(), 1, Integer::sum);
                }
                case FIRST_OF_DAY -> daysWithBonus.add(entry.localDate());
                case PERSONAL_BEST -> {
                    paidBests.add(entry.liftId());
                    bestKeys.add(entry.sourceKey());
                }
                case VERIFIED -> paidVerified.add(entry.liftId());
                default -> {
                    // Board and achievement XP are not reconciled here.
                }
            }
        }

        List<XpEntry> grants = new ArrayList<>();
        for (LiftRecord lift : history.lifts()) {
            LocalDate day = history.localDate(lift);
            if (!paidLifts.contains(lift.id()) && paidPerDay.getOrDefault(day, 0) < amounts.paidLiftsPerDay()) {
                grants.add(new XpEntry(XpSource.LIFT, lift.id().toString(), lift.id(), day, amounts.lift()));
                paidPerDay.merge(day, 1, Integer::sum);
            }
            if (daysWithBonus.add(day)) {
                grants.add(new XpEntry(XpSource.FIRST_OF_DAY, day.toString(), lift.id(), day, amounts.firstOfDay()));
            }
            String bestKey = lift.liftType() + ":" + day;
            if (history.isPersonalBest(lift.id()) && !paidBests.contains(lift.id()) && bestKeys.add(bestKey)) {
                grants.add(new XpEntry(XpSource.PERSONAL_BEST, bestKey, lift.id(), day, amounts.personalBest()));
            }
            if (verifiedXp && lift.verified() && !paidVerified.contains(lift.id())) {
                grants.add(new XpEntry(XpSource.VERIFIED, lift.id().toString(), lift.id(), day, amounts.verified()));
            }
        }
        return new Plan(grants, reversals);
    }

    /**
     * Works out the XP for a board move: a pass, and taking first place.
     *
     * @param move what happened on the board
     * @param day the lifter's local date now
     * @param passesPaidToday how many passes already paid XP today
     * @param tookFirstRecently whether taking first place on this gym, lift and board already paid
     *     within the cooldown
     * @param amounts the XP amounts and limits
     * @return the entries to add
     */
    public static List<XpEntry> forBoardMove(BoardMove move, LocalDate day, long passesPaidToday,
            boolean tookFirstRecently, XpAmounts amounts) {
        List<XpEntry> grants = new ArrayList<>();
        if (move.passed() > 0 && passesPaidToday < amounts.paidPassesPerDay()) {
            grants.add(new XpEntry(XpSource.PASSED, move.tier() + ":" + move.liftId(), move.liftId(), day,
                    amounts.passed()));
        }
        if (move.tookFirst() && !tookFirstRecently) {
            grants.add(new XpEntry(XpSource.TOOK_FIRST, move.boardKey() + ":" + move.liftId(), move.liftId(), day,
                    amounts.tookFirst()));
        }
        return grants;
    }
}
