package com.liftboard.users.service;

import com.liftboard.users.domain.Relationship;
import com.liftboard.users.repository.SocialQueries;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read-only answers about follows and blocks, for other features (docs/adr/0012). The feed uses it
 * to check blocks on comments and likes; the leaderboard uses it so a blocked lifter's row cannot
 * be opened.
 */
@Service
@Transactional(readOnly = true)
public class RelationshipService {

    private final SocialQueries social;

    /**
     * Creates the service.
     *
     * @param social follow and block records
     */
    public RelationshipService(SocialQueries social) {
        this.social = social;
    }

    /**
     * Reads how a viewer and another person are connected.
     *
     * @param viewerId the viewer
     * @param otherId the other person
     * @return the relationship, seen from the viewer; {@link Relationship#NONE} for oneself
     */
    public Relationship between(UUID viewerId, UUID otherId) {
        return viewerId.equals(otherId) ? Relationship.NONE : social.relationship(viewerId, otherId);
    }

    /**
     * Finds which of some people are in a block with the viewer, in either direction. One query,
     * however many people.
     *
     * @param viewerId the viewer
     * @param others the people to check
     * @return those blocked by or blocking the viewer
     */
    public Set<UUID> blockedEitherWay(UUID viewerId, Collection<UUID> others) {
        return social.blockedEitherWay(viewerId, others);
    }
}
