package com.liftboard.users.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Who may see what (docs/PLAN.md section 14.8): one parameterized test over every combination of
 * public or followers-only profile, follow state both ways, and blocks both ways, against the rule
 * written out independently here.
 */
class AudienceTest {

    static Stream<Arguments> everyCombination() {
        List<Arguments> all = new ArrayList<>();
        for (ProfileVisibility visibility : ProfileVisibility.values()) {
            for (FollowState following : FollowState.values()) {
                for (FollowState followedBy : FollowState.values()) {
                    for (boolean blocking : new boolean[] {false, true}) {
                        for (boolean blockedBy : new boolean[] {false, true}) {
                            all.add(Arguments.of(visibility, new Relationship(following, followedBy, blocking, blockedBy)));
                        }
                    }
                }
            }
        }
        return all.stream();
    }

    @ParameterizedTest(name = "{0} profile, {1}")
    @MethodSource("everyCombination")
    void aViewerSeesActivityOnlyWhenPublicOrAnAcceptedFollowerAndNeverAcrossABlock(ProfileVisibility visibility,
            Relationship relationship) {
        boolean blocked = relationship.blocking() || relationship.blockedBy();
        boolean expectedProfile = !blocked;
        boolean expectedActivity = !blocked
                && (visibility == ProfileVisibility.PUBLIC || relationship.following() == FollowState.ACCEPTED);

        assertThat(Audience.canSeeProfile(false, relationship)).isEqualTo(expectedProfile);
        assertThat(Audience.canSeeActivity(false, visibility, relationship)).isEqualTo(expectedActivity);
    }

    @ParameterizedTest(name = "own {0} profile, {1}")
    @MethodSource("everyCombination")
    void ownersAlwaysSeeTheirOwnProfileAndActivity(ProfileVisibility visibility, Relationship relationship) {
        assertThat(Audience.canSeeProfile(true, relationship)).isTrue();
        assertThat(Audience.canSeeActivity(true, visibility, relationship)).isTrue();
    }

    @ParameterizedTest(name = "{0} profile, {1}")
    @MethodSource("everyCombination")
    void aPostForEveryoneFollowsTheProfileAndAFollowersOnlyPostNeedsAnAcceptedFollow(ProfileVisibility visibility,
            Relationship relationship) {
        boolean blocked = relationship.blocking() || relationship.blockedBy();
        boolean accepted = relationship.following() == FollowState.ACCEPTED;
        boolean expectedPublicPost = !blocked && (visibility == ProfileVisibility.PUBLIC || accepted);
        boolean expectedFollowersPost = !blocked && accepted;

        assertThat(Audience.canSeePost(false, visibility, relationship, true)).isEqualTo(expectedPublicPost);
        assertThat(Audience.canSeePost(false, visibility, relationship, false)).isEqualTo(expectedFollowersPost);
        assertThat(Audience.canSeePost(true, visibility, relationship, false)).as("own post").isTrue();
    }

    @Test
    void onlyAPublicProfileCanPostForEveryone() {
        assertThat(Audience.canPostForEveryone(ProfileVisibility.PUBLIC)).isTrue();
        assertThat(Audience.canPostForEveryone(ProfileVisibility.FOLLOWERS)).isFalse();
    }

    @Test
    void aPendingRequestDoesNotOpenAFollowersOnlyProfile() {
        Relationship requested = new Relationship(FollowState.REQUESTED, FollowState.NONE, false, false);
        assertThat(Audience.canSeeActivity(false, ProfileVisibility.FOLLOWERS, requested)).isFalse();
        assertThat(Audience.canSeeProfile(false, requested)).isTrue();
    }

    @Test
    void beingFollowedByTheOwnerIsNotEnough() {
        Relationship followedBy = new Relationship(FollowState.NONE, FollowState.ACCEPTED, false, false);
        assertThat(Audience.canSeeActivity(false, ProfileVisibility.FOLLOWERS, followedBy)).isFalse();
    }

    @Test
    void followingAPublicProfileIsImmediateAndAFollowersOnlyOneIsARequest() {
        assertThat(Audience.followOutcome(ProfileVisibility.PUBLIC)).isEqualTo(FollowState.ACCEPTED);
        assertThat(Audience.followOutcome(ProfileVisibility.FOLLOWERS)).isEqualTo(FollowState.REQUESTED);
    }

    @Test
    void friendsAreTwoAcceptedFollows() {
        assertThat(new Relationship(FollowState.ACCEPTED, FollowState.ACCEPTED, false, false).friends()).isTrue();
        assertThat(new Relationship(FollowState.ACCEPTED, FollowState.REQUESTED, false, false).friends()).isFalse();
        assertThat(new Relationship(FollowState.REQUESTED, FollowState.ACCEPTED, false, false).friends()).isFalse();
        assertThat(Relationship.NONE.friends()).isFalse();
    }

    @Test
    void aBlockEitherWayCounts() {
        assertThat(new Relationship(FollowState.NONE, FollowState.NONE, true, false).blockedEitherWay()).isTrue();
        assertThat(new Relationship(FollowState.NONE, FollowState.NONE, false, true).blockedEitherWay()).isTrue();
        assertThat(Relationship.NONE.blockedEitherWay()).isFalse();
    }

    @Test
    void requiresItsValues() {
        assertThatThrownBy(() -> new Relationship(null, FollowState.NONE, false, false))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> Audience.canSeeProfile(false, null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> Audience.canSeeActivity(false, null, Relationship.NONE))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new FollowChanged(null, java.util.UUID.randomUUID()))
                .isInstanceOf(NullPointerException.class);
    }
}
