package com.liftboard.users.service;

import com.liftboard.users.domain.Division;
import com.liftboard.users.domain.FollowCounts;
import com.liftboard.users.domain.ProfileVisibility;
import com.liftboard.users.domain.Relationship;
import com.liftboard.users.domain.UnitPreference;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Read models returned by {@link ProfileService}. Controllers turn them into API responses. */
public final class ProfileViews {

    private ProfileViews() {
    }

    /**
     * Everything about the caller's own account. Contains private fields, so it is only ever
     * returned to the account's owner.
     *
     * @param id the user id
     * @param email the email address
     * @param username the username
     * @param displayName the display name, or {@code null}
     * @param bio the bio, or {@code null}
     * @param avatarUrl a signed URL of the avatar, or {@code null}
     * @param birthDate the birth date
     * @param division the division
     * @param heightCm the height, or {@code null}
     * @param bodyWeightKg the latest body weight, or {@code null}
     * @param bodyWeightRecordedAt when it was measured, or {@code null}
     * @param unitPreference kilograms or pounds
     * @param profileVisibility who can see the profile
     * @param hideBodyStats whether age group and weight class are hidden from others
     * @param showOnLeaderboards whether lifts appear on leaderboards
     * @param createdAt when the account was created
     * @param counts followers, following and friends
     * @param pendingFollowRequests requests waiting for the owner to accept or decline
     */
    public record MyProfile(UUID id, String email, String username, String displayName, String bio,
            String avatarUrl, LocalDate birthDate, Division division, Integer heightCm, BigDecimal bodyWeightKg,
            Instant bodyWeightRecordedAt, UnitPreference unitPreference, ProfileVisibility profileVisibility,
            boolean hideBodyStats, boolean showOnLeaderboards, Instant createdAt, FollowCounts counts,
            int pendingFollowRequests) {
    }

    /**
     * What another signed-in user may see. Never contains the email, birth date, height or weight.
     *
     * @param username the username
     * @param displayName the display name, or {@code null}
     * @param avatarUrl a signed URL of the avatar, or {@code null}
     * @param bio the bio; {@code null} when the profile is private to the viewer
     * @param division the division; {@code null} when the profile is private to the viewer
     * @param isPrivate {@code true} when the viewer may not see the full profile
     * @param isSelf {@code true} when viewers look at their own profile
     * @param memberSince when the account was created
     * @param counts followers, following and friends; shown even when the profile is private
     * @param relationship how the viewer and this person are connected; {@link Relationship#NONE}
     *     on the viewer's own profile
     */
    public record PublicProfile(String username, String displayName, String avatarUrl, String bio,
            Division division, boolean isPrivate, boolean isSelf, Instant memberSince, FollowCounts counts,
            Relationship relationship) {
    }

    /**
     * Changes to the caller's profile. A {@code null} field is left unchanged. An empty display
     * name or bio clears it.
     *
     * @param displayName the new display name
     * @param bio the new bio
     * @param birthDate the new birth date
     * @param division the new division
     * @param heightCm the new height in centimetres
     * @param unitPreference the new unit preference
     * @param profileVisibility the new visibility
     * @param hideBodyStats whether to hide age group and weight class
     * @param showOnLeaderboards whether to appear on leaderboards
     */
    public record ProfileChanges(String displayName, String bio, LocalDate birthDate, Division division,
            Integer heightCm, UnitPreference unitPreference, ProfileVisibility profileVisibility,
            Boolean hideBodyStats, Boolean showOnLeaderboards) {
    }

    /**
     * One body-weight measurement, for its owner.
     *
     * @param weightKg kilograms
     * @param recordedAt when it was measured
     */
    public record BodyWeight(BigDecimal weightKg, Instant recordedAt) {
    }

    /**
     * The private facts that place a user's lifts in brackets. Server-side only: never returned to
     * anyone, not even the owner, through this type.
     *
     * @param division the current division
     * @param birthDate the birth date
     * @param bodyWeightKg the latest body weight, or {@code null} if none was recorded
     * @param bodyWeightRecordedAt when it was measured, or {@code null}
     */
    public record LifterFacts(Division division, LocalDate birthDate, BigDecimal bodyWeightKg,
            Instant bodyWeightRecordedAt) {

        /** Never prints the private values. */
        @Override
        public String toString() {
            return "LifterFacts[division=" + division + "]";
        }
    }

    /**
     * Whether a viewer may see a user's activity (lifts, stats, posts and follower lists).
     *
     * @param userId the profile's owner
     * @param username their username
     * @param visible {@code true} if the viewer may see it
     * @param isSelf {@code true} if the viewer is the owner
     */
    public record ActivityAccess(UUID userId, String username, boolean visible, boolean isSelf) {
    }

    /**
     * A person in a list, as the app shows them.
     *
     * @param username the username
     * @param displayName the display name, or {@code null}
     * @param avatarUrl a signed URL of the avatar, or {@code null}
     */
    public record PersonView(String username, String displayName, String avatarUrl) {
    }

    /**
     * One page of a list of people.
     *
     * @param people the people, in the list's order
     * @param nextCursor where the next page starts, or {@code null} on the last page
     */
    public record PeoplePage(List<PersonView> people, String nextCursor) {

        /** Copies the list. */
        public PeoplePage {
            people = List.copyOf(people);
        }
    }
}
