package com.liftboard.feed.domain;

/**
 * Who a post is for, chosen by its author (docs/adr/0014). A followers-only profile can only make
 * followers-only posts, and a block always hides a post (see {@code users.domain.Audience}).
 */
public enum PostAudience {
    /** Everyone: the Nearby tab around the post's gym, the author's profile, and followers' feeds. */
    PUBLIC,
    /** Only the author's accepted followers, in their feeds and on the author's profile. */
    FOLLOWERS
}
