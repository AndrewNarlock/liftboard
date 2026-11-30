package com.liftboard.users.service;

import com.liftboard.common.error.ApiException;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.common.error.FieldViolation;
import com.liftboard.common.outbox.OutboxWriter;
import com.liftboard.users.domain.FollowChanged;
import com.liftboard.users.domain.User;
import com.liftboard.users.repository.SocialQueries;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Blocking (docs/PLAN.md sections 5.6 and 14.1). A block removes follows and requests in both
 * directions and hides each person from the other everywhere, except as a name on gym boards that
 * cannot be opened (docs/adr/0012). Neither person is notified.
 */
@Service
public class BlockService {

    private final ProfileService profiles;
    private final SocialQueries social;
    private final OutboxWriter outbox;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param profiles finds the other person
     * @param social block and follow records
     * @param outbox announces removed follows, so counts are recounted
     * @param clock the application clock
     */
    public BlockService(ProfileService profiles, SocialQueries social, OutboxWriter outbox, Clock clock) {
        this.profiles = profiles;
        this.social = social;
        this.outbox = outbox;
        this.clock = clock;
    }

    /**
     * Blocks someone. Blocking someone already blocked changes nothing. Works even if they blocked
     * the caller first, so nobody learns that from a refusal.
     *
     * @param viewerId the caller
     * @param username whom to block
     * @throws ApiException {@code NOT_FOUND} for an unknown user; {@code VALIDATION_FAILED} for oneself
     */
    @Transactional
    public void block(UUID viewerId, String username) {
        User target = other(viewerId, username);
        social.insertBlock(viewerId, target.id(), clock.instant());
        for (FollowChanged removed : social.deleteFollowsBetween(viewerId, target.id())) {
            outbox.append(FollowChanged.EVENT_TYPE, removed);
        }
    }

    /**
     * Unblocks someone. Follows removed by the block do not come back.
     *
     * @param viewerId the caller
     * @param username whom to unblock
     * @throws ApiException {@code NOT_FOUND} for an unknown user; {@code VALIDATION_FAILED} for oneself
     */
    @Transactional
    public void unblock(UUID viewerId, String username) {
        social.deleteBlock(viewerId, other(viewerId, username).id());
    }

    private User other(UUID viewerId, String username) {
        User user = profiles.liveByUsername(username);
        if (user.id().equals(viewerId)) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "You cannot block yourself.",
                    List.of(new FieldViolation("username", "must be someone else")), null);
        }
        return user;
    }
}
