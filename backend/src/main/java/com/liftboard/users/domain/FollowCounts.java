package com.liftboard.users.domain;

/**
 * How many people follow someone, they follow, and are their friends (mutual follows).
 *
 * @param followers accepted followers
 * @param following accepted follows
 * @param friends people who follow and are followed back
 */
public record FollowCounts(int followers, int following, int friends) {

    /** Counts for someone with no follows. */
    public static final FollowCounts ZERO = new FollowCounts(0, 0, 0);
}
