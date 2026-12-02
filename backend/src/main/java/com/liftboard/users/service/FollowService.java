package com.liftboard.users.service;

import com.liftboard.common.error.ApiException;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.common.error.FieldViolation;
import com.liftboard.common.outbox.OutboxWriter;
import com.liftboard.common.ratelimit.RateLimit;
import com.liftboard.common.ratelimit.RateLimiter;
import com.liftboard.notifications.domain.NewNotification;
import com.liftboard.notifications.domain.NotificationType;
import com.liftboard.notifications.service.Notifier;
import com.liftboard.users.domain.Audience;
import com.liftboard.users.domain.FollowChanged;
import com.liftboard.users.domain.FollowState;
import com.liftboard.users.domain.Relationship;
import com.liftboard.users.domain.User;
import com.liftboard.users.repository.SocialQueries;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Following, follow requests and removing followers (docs/PLAN.md section 14.1). The caller always
 * comes from the access token. Anyone in a block with the caller looks like an unknown user.
 *
 * <p>Every change to an accepted follow writes a {@link FollowChanged} outbox event in the same
 * transaction, so both people's counts are recounted (docs/adr/0011).
 */
@Service
public class FollowService {

    private final ProfileService profiles;
    private final SocialQueries social;
    private final OutboxWriter outbox;
    private final Notifier notifier;
    private final RateLimiter rateLimiter;
    private final SocialProperties properties;
    private final RateLimit followsPerDay;
    private final RateLimit requestsPerDay;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param profiles finds the other person
     * @param social follow records
     * @param outbox announces changes, so counts are recounted
     * @param notifier tells people about new followers, requests and accepted requests
     * @param rateLimiter enforces the daily limits
     * @param properties the daily limits and the decline cooldown
     * @param clock the application clock
     */
    public FollowService(ProfileService profiles, SocialQueries social, OutboxWriter outbox, Notifier notifier,
            RateLimiter rateLimiter, SocialProperties properties, Clock clock) {
        this.profiles = profiles;
        this.social = social;
        this.outbox = outbox;
        this.notifier = notifier;
        this.rateLimiter = rateLimiter;
        this.properties = properties;
        this.followsPerDay = new RateLimit("follow-user", properties.followsPerDay(), Duration.ofDays(1));
        this.requestsPerDay = new RateLimit("follow-request-user", properties.requestsPerDay(), Duration.ofDays(1));
        this.clock = clock;
    }

    /**
     * Follows someone: at once on a public profile, as a request on a followers-only one. Following
     * someone already followed (or asked) changes nothing.
     *
     * @param viewerId the caller
     * @param username whom to follow
     * @return the relationship afterwards
     * @throws ApiException {@code NOT_FOUND} for an unknown or blocked user; {@code VALIDATION_FAILED}
     *     for oneself; {@code CONFLICT} when a declined request is sent again too soon;
     *     {@code RATE_LIMITED} past the daily limits
     */
    @Transactional
    public Relationship follow(UUID viewerId, String username) {
        User target = other(viewerId, username, "You cannot follow yourself.");
        Relationship before = social.relationship(viewerId, target.id());
        if (before.blockedEitherWay()) {
            throw ProfileService.noSuchUser();
        }
        if (before.following() != FollowState.NONE) {
            return before;
        }
        FollowState outcome = Audience.followOutcome(target.profileVisibility());
        Instant now = clock.instant();
        if (outcome == FollowState.REQUESTED) {
            Optional<Instant> declined = social.declinedAt(viewerId, target.id());
            if (declined.isPresent() && declined.get().isAfter(now.minus(properties.declineCooldown()))) {
                LocalDate again = LocalDate.ofInstant(declined.get().plus(properties.declineCooldown()), ZoneOffset.UTC);
                throw new ApiException(ErrorCode.CONFLICT, "You can ask to follow this lifter again from " + again + ".");
            }
        }
        rateLimiter.consume(followsPerDay, viewerId.toString());
        if (outcome == FollowState.REQUESTED) {
            rateLimiter.consume(requestsPerDay, viewerId.toString());
        }
        if (social.insertFollow(viewerId, target.id(), outcome, now)) {
            if (outcome == FollowState.ACCEPTED) {
                outbox.append(FollowChanged.EVENT_TYPE, new FollowChanged(viewerId, target.id()));
                notifier.notify(NewNotification.newFollower(viewerId, target.id()));
            } else {
                notifier.notify(NewNotification.followRequest(viewerId, target.id()));
            }
        }
        return social.relationship(viewerId, target.id());
    }

    /**
     * Stops following someone, or withdraws a request. Never notifies the other person.
     *
     * @param viewerId the caller
     * @param username whom to unfollow
     * @return the relationship afterwards
     * @throws ApiException {@code NOT_FOUND} for an unknown or blocked user
     */
    @Transactional
    public Relationship unfollow(UUID viewerId, String username) {
        User target = visibleOther(viewerId, username);
        Optional<FollowState> removed = social.deleteFollow(viewerId, target.id(), FollowState.NONE);
        if (removed.isPresent() && removed.get() == FollowState.ACCEPTED) {
            outbox.append(FollowChanged.EVENT_TYPE, new FollowChanged(viewerId, target.id()));
            notifier.retractFollow(NotificationType.NEW_FOLLOWER, viewerId, target.id());
        } else if (removed.isPresent()) {
            notifier.retractFollow(NotificationType.FOLLOW_REQUEST, viewerId, target.id());
        }
        return social.relationship(viewerId, target.id());
    }

    /**
     * Accepts someone's request to follow the caller.
     *
     * @param ownerId the caller, who was asked
     * @param username who asked
     * @throws ApiException {@code NOT_FOUND} if there is no such pending request
     */
    @Transactional
    public void acceptRequest(UUID ownerId, String username) {
        User follower = visibleOther(ownerId, username);
        if (!social.acceptRequest(follower.id(), ownerId, clock.instant())) {
            throw noSuchRequest();
        }
        outbox.append(FollowChanged.EVENT_TYPE, new FollowChanged(follower.id(), ownerId));
        notifier.retractFollow(NotificationType.FOLLOW_REQUEST, follower.id(), ownerId);
        notifier.notify(NewNotification.followAccepted(ownerId, follower.id()));
    }

    /**
     * Declines someone's request to follow the caller. The same person cannot ask again for 30 days
     * (by default). Never notifies them.
     *
     * @param ownerId the caller, who was asked
     * @param username who asked
     * @throws ApiException {@code NOT_FOUND} if there is no such pending request
     */
    @Transactional
    public void declineRequest(UUID ownerId, String username) {
        User follower = visibleOther(ownerId, username);
        if (social.deleteFollow(follower.id(), ownerId, FollowState.REQUESTED).isEmpty()) {
            throw noSuchRequest();
        }
        social.recordDecline(follower.id(), ownerId, clock.instant());
        notifier.retractFollow(NotificationType.FOLLOW_REQUEST, follower.id(), ownerId);
    }

    /**
     * Removes one of the caller's followers. Never notifies them; they may follow (or ask) again.
     *
     * @param ownerId the caller
     * @param username the follower to remove
     * @throws ApiException {@code NOT_FOUND} for an unknown or blocked user
     */
    @Transactional
    public void removeFollower(UUID ownerId, String username) {
        User follower = visibleOther(ownerId, username);
        if (social.deleteFollow(follower.id(), ownerId, FollowState.ACCEPTED).isPresent()) {
            outbox.append(FollowChanged.EVENT_TYPE, new FollowChanged(follower.id(), ownerId));
            notifier.retractFollow(NotificationType.NEW_FOLLOWER, follower.id(), ownerId);
        }
    }

    /**
     * Reads how the caller and someone are connected (docs/PLAN.md section 14.1: one call per
     * profile screen).
     *
     * @param viewerId the caller
     * @param username the other person
     * @return the relationship; {@link Relationship#NONE} for oneself
     * @throws ApiException {@code NOT_FOUND} for an unknown or blocked user
     */
    @Transactional(readOnly = true)
    public Relationship relationship(UUID viewerId, String username) {
        User user = profiles.liveByUsername(username);
        if (user.id().equals(viewerId)) {
            return Relationship.NONE;
        }
        Relationship relationship = social.relationship(viewerId, user.id());
        if (relationship.blockedEitherWay()) {
            throw ProfileService.noSuchUser();
        }
        return relationship;
    }

    private User other(UUID viewerId, String username, String selfMessage) {
        User user = profiles.liveByUsername(username);
        if (user.id().equals(viewerId)) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, selfMessage,
                    List.of(new FieldViolation("username", "must be someone else")), null);
        }
        return user;
    }

    private User visibleOther(UUID viewerId, String username) {
        User user = other(viewerId, username, "That is you.");
        if (social.relationship(viewerId, user.id()).blockedEitherWay()) {
            throw ProfileService.noSuchUser();
        }
        return user;
    }

    private static ApiException noSuchRequest() {
        return new ApiException(ErrorCode.NOT_FOUND, "No such follow request.");
    }
}
