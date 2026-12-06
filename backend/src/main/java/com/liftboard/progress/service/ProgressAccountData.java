package com.liftboard.progress.service;

import com.liftboard.common.account.AccountDeletedEvent;
import com.liftboard.common.account.PersonalDataContributor;
import com.liftboard.progress.repository.ProgressQueries;
import com.liftboard.progress.repository.ProgressQueries.EarnedRow;
import com.liftboard.progress.repository.ProgressQueries.ExportedXp;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The progress feature's part in account deletion and data export: the level, the XP ledger and
 * the achievements go with the account and are exported in full to their owner.
 */
@Component
public class ProgressAccountData implements PersonalDataContributor {

    private final ProgressQueries queries;

    /**
     * Creates the component.
     *
     * @param queries progress data
     */
    public ProgressAccountData(ProgressQueries queries) {
        this.queries = queries;
    }

    /**
     * Deletes everything progress holds about the deleted account, inside the deleting transaction.
     *
     * @param event the deletion
     */
    @EventListener
    public void onAccountDeleted(AccountDeletedEvent event) {
        queries.deleteAllFor(event.userId());
    }

    @Override
    public String sectionName() {
        return "progress";
    }

    @Override
    @Transactional(readOnly = true)
    public Object exportFor(UUID userId) {
        var row = queries.find(userId);
        List<ExportedAchievement> achievements = queries.earned(userId).values().stream()
                .sorted(Comparator.comparing(EarnedRow::earnedAt))
                .map(e -> new ExportedAchievement(e.achievement().key(), e.achievement().title(), e.earnedAt(),
                        e.verified()))
                .toList();
        return new ExportedProgress(row.map(r -> r.totalXp()).orElse(0L), row.map(r -> r.level()).orElse(1),
                row.map(r -> r.timeZone()).orElse("UTC"), achievements, queries.showcase(userId),
                queries.xpHistory(userId));
    }

    /**
     * The progress section of the data export.
     *
     * @param totalXp the XP total
     * @param level the level
     * @param timeZone the time zone the phone last sent
     * @param achievements earned achievements, oldest first
     * @param showcase the badges shown on the profile, by slot
     * @param xp every XP entry, newest first, including ones taken back
     */
    public record ExportedProgress(long totalXp, int level, String timeZone, List<ExportedAchievement> achievements,
            List<String> showcase, List<ExportedXp> xp) {
    }

    /**
     * One earned achievement in the export.
     *
     * @param key the achievement
     * @param name the badge's name
     * @param earnedAt when
     * @param verified whether a verified lift reached it
     */
    public record ExportedAchievement(String key, String name, Instant earnedAt, boolean verified) {
    }
}
