package com.liftboard.notifications.service;

import com.liftboard.notifications.repository.NotificationQueries;
import com.liftboard.common.account.AccountDeletedEvent;
import com.liftboard.common.account.PersonalDataContributor;
import java.util.UUID;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * The notifications feature's part in account deletion and data export: on deletion it removes the
 * account's devices, switches, push log and every notification it received or caused, in the
 * deleting transaction; the export lists notifications received, devices (platform and dates only,
 * never the token) and switches.
 */
@Component
public class NotificationAccountData implements PersonalDataContributor {

    private final NotificationQueries queries;

    /**
     * Creates the component.
     *
     * @param queries notification records
     */
    public NotificationAccountData(NotificationQueries queries) {
        this.queries = queries;
    }

    /**
     * Removes the deleted account's notification data.
     *
     * @param event the deletion
     */
    @EventListener
    public void onAccountDeleted(AccountDeletedEvent event) {
        queries.deleteAllFor(event.userId());
    }

    @Override
    public String sectionName() {
        return "notifications";
    }

    @Override
    public Object exportFor(UUID userId) {
        return queries.exportFor(userId);
    }
}
