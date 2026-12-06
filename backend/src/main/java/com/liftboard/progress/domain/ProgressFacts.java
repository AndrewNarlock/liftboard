package com.liftboard.progress.domain;

import com.liftboard.progress.domain.Achievement.Scope;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * What achievements are decided from. Each part is loaded only when the event at hand can change
 * it, so a like does not reload every lift; a part that was not loaded is {@code null}, and the
 * achievements that need it are left alone.
 *
 * @param lifts the lifter's lifts, or {@code null}
 * @param social follows, posts and likes, or {@code null}
 * @param boards first places and board moments, or {@code null}
 * @param foundingLifter whether the account signed up early enough, or {@code null}
 */
public record ProgressFacts(LiftHistory lifts, Social social, Boards boards, Boolean foundingLifter) {

    /**
     * Follows, posts and likes.
     *
     * @param posts posts written
     * @param following people followed (accepted)
     * @param followers followers (accepted)
     * @param friends people who follow back
     * @param mostLikesOnOnePost the most likes on any one post, from other people
     */
    public record Social(long posts, long following, long followers, long friends, long mostLikesOnOnePost) {
    }

    /** Something that happened on a board just now; it cannot be read back later. */
    public enum Moment {
        /** The lifter passed someone on an all-time board. */
        PASSED_SOMEONE,
        /** The lifter reached the top 3 of an all-time board. */
        PODIUM,
        /** The lifter reached the top 3 of a Verified all-time board. */
        VERIFIED_PODIUM
    }

    /**
     * First places and board moments.
     *
     * @param firstPlaces the first places the lifter holds now
     * @param moments what just happened, if this is a board event
     * @param heldFirstForThirtyDays whether the lifter has held a first place for 30 days in a row
     */
    public record Boards(List<FirstPlace> firstPlaces, Set<Moment> moments, boolean heldFirstForThirtyDays) {

        /** Copies the collections. */
        public Boards {
            firstPlaces = List.copyOf(Objects.requireNonNull(firstPlaces, "firstPlaces"));
            moments = moments.isEmpty() ? EnumSet.noneOf(Moment.class) : EnumSet.copyOf(moments);
        }
    }

    /**
     * Returns whether the facts an achievement needs were loaded.
     *
     * @param scope the achievement's scope
     * @return {@code true} if it can be decided
     */
    public boolean has(Scope scope) {
        return switch (scope) {
            case LIFTS -> lifts != null;
            case SOCIAL -> social != null;
            case BOARDS -> boards != null;
            case ACCOUNT -> foundingLifter != null;
        };
    }
}
