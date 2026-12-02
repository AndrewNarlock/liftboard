package com.liftboard.moderation.service;

import com.liftboard.common.account.AccountDeletedEvent;
import com.liftboard.common.account.PersonalDataContributor;
import com.liftboard.moderation.repository.ReportQueries;
import java.util.UUID;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * The moderation feature's part in account deletion and data export. Reports a person made are
 * their personal data: listed in the export (never who else reported the same thing) and deleted
 * with the account. Reports about the person stay until the account is purged, so moderators can
 * still see what happened.
 */
@Component
public class ModerationAccountData implements PersonalDataContributor {

    private final ReportQueries reports;

    /**
     * Creates the component.
     *
     * @param reports report records
     */
    public ModerationAccountData(ReportQueries reports) {
        this.reports = reports;
    }

    /**
     * Deletes the reports a deleted account made.
     *
     * @param event the deletion
     */
    @EventListener
    public void onAccountDeleted(AccountDeletedEvent event) {
        reports.deleteByReporter(event.userId());
    }

    @Override
    public String sectionName() {
        return "reports";
    }

    @Override
    public Object exportFor(UUID userId) {
        return reports.exportFor(userId);
    }
}
