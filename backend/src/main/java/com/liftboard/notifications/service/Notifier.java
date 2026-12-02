package com.liftboard.notifications.service;

import com.liftboard.common.id.Ids;
import com.liftboard.notifications.domain.NewNotification;
import com.liftboard.notifications.domain.NotificationType;
import com.liftboard.notifications.repository.NotificationQueries;
import java.time.Clock;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * What other features call to tell someone about something (docs/adr/0017). Call it inside the
 * transaction that makes the change, so the notification is saved exactly when the change is.
 *
 * <p>Writing a notification only adds it to the recipient's in-app list. The push job decides later
 * whether, and grouped with what, it becomes a push.
 */
@Service
public class Notifier {

    private final NotificationQueries queries;
    private final Clock clock;

    /**
     * Creates the notifier.
     *
     * @param queries notification records
     * @param clock the application clock
     */
    public Notifier(NotificationQueries queries, Clock clock) {
        this.queries = queries;
        this.clock = clock;
    }

    /**
     * Saves a notification. An event that was already saved (same key) is ignored.
     *
     * @param notification what to tell whom
     * @return {@code true} if it was saved
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean notify(NewNotification notification) {
        return queries.insert(Ids.newId(clock), notification, clock.instant());
    }

    /**
     * Takes back the notification of a like that was removed.
     *
     * @param actorId who unliked
     * @param postId the post
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void retractLike(UUID actorId, UUID postId) {
        queries.retract(NewNotification.likeKey(actorId, postId));
    }

    /**
     * Takes back a follow-related notification: an unfollow, or a request that was withdrawn,
     * accepted or declined.
     *
     * @param type {@link NotificationType#NEW_FOLLOWER} or {@link NotificationType#FOLLOW_REQUEST}
     * @param actorId who followed or asked
     * @param recipientId whom
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void retractFollow(NotificationType type, UUID actorId, UUID recipientId) {
        queries.retract(NewNotification.followKey(type, actorId, recipientId));
    }
}
