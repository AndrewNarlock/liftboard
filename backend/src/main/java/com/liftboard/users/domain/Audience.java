package com.liftboard.users.domain;

import java.util.Objects;

/**
 * Who may see what of another person (docs/PLAN.md sections 14.1 and 14.2, docs/adr/0012). Pure
 * rules, so every combination is tested without a database. The feed's SQL applies the same rules
 * to many authors at once; its tests check it agrees with these.
 *
 * <ul>
 *   <li>A block in either direction hides each person from the other everywhere, except as a name on
 *       a gym board, which cannot be opened.
 *   <li>A public profile shows its activity (lifts, stats, posts, follower lists) to everyone else.
 *   <li>A followers-only profile shows its activity only to accepted followers; others see the name,
 *       picture and follow counts, and can ask to follow.
 *   <li>A post is for everyone or only for followers (docs/adr/0014); a followers-only post stays
 *       hidden from non-followers even on a public profile.
 * </ul>
 */
public final class Audience {

    private Audience() {
    }

    /**
     * Returns whether a viewer may open someone's profile at all.
     *
     * @param self whether viewers look at their own profile
     * @param relationship the viewer's relationship to the owner
     * @return {@code false} if either blocked the other
     */
    public static boolean canSeeProfile(boolean self, Relationship relationship) {
        Objects.requireNonNull(relationship, "relationship");
        return self || !relationship.blockedEitherWay();
    }

    /**
     * Returns whether a viewer may see someone's lifts, stats, posts and follower lists.
     *
     * @param self whether viewers look at their own activity
     * @param visibility the owner's profile visibility
     * @param relationship the viewer's relationship to the owner
     * @return {@code true} for the owner, and for others when the profile is public or they follow it,
     *     unless either blocked the other
     */
    public static boolean canSeeActivity(boolean self, ProfileVisibility visibility, Relationship relationship) {
        Objects.requireNonNull(visibility, "visibility");
        if (!canSeeProfile(self, relationship)) {
            return false;
        }
        return self || visibility == ProfileVisibility.PUBLIC || relationship.following() == FollowState.ACCEPTED;
    }

    /**
     * Returns whether a viewer may see one post (docs/adr/0014). A post for everyone is seen by
     * everyone who may see the author's activity; a followers-only post only by the author and
     * accepted followers, even on a public profile. A followers-only profile's posts are never
     * public, whatever the post says.
     *
     * @param self whether viewers look at their own post
     * @param visibility the author's profile visibility
     * @param relationship the viewer's relationship to the author
     * @param forEveryone whether the author made the post for everyone
     * @return whether the viewer may see it
     */
    public static boolean canSeePost(boolean self, ProfileVisibility visibility, Relationship relationship,
            boolean forEveryone) {
        if (!canSeeActivity(self, visibility, relationship)) {
            return false;
        }
        return self || forEveryone || relationship.following() == FollowState.ACCEPTED;
    }

    /**
     * Returns whether someone may make a post for everyone.
     *
     * @param visibility their profile visibility
     * @return {@code true} only for a public profile; a followers-only profile's posts are for its
     *     followers
     */
    public static boolean canPostForEveryone(ProfileVisibility visibility) {
        return Objects.requireNonNull(visibility, "visibility") == ProfileVisibility.PUBLIC;
    }

    /**
     * Returns what tapping Follow does on a profile.
     *
     * @param visibility the profile's visibility
     * @return {@link FollowState#ACCEPTED} on a public profile, {@link FollowState#REQUESTED} on a
     *     followers-only one
     */
    public static FollowState followOutcome(ProfileVisibility visibility) {
        Objects.requireNonNull(visibility, "visibility");
        return visibility == ProfileVisibility.PUBLIC ? FollowState.ACCEPTED : FollowState.REQUESTED;
    }
}
