package com.liftboard.users.api;

import com.liftboard.users.domain.Division;
import com.liftboard.users.domain.ProfileVisibility;
import com.liftboard.users.domain.UnitPreference;
import com.liftboard.users.service.ProfileViews.MyProfile;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * The caller's own profile, including private fields. Returned only to the account owner.
 *
 * @param id the user id
 * @param email the email address
 * @param username the username
 * @param displayName the display name
 * @param bio the bio
 * @param avatarUrl a short-lived signed URL of the avatar; may be relative to the API base URL
 * @param birthDate the birth date
 * @param division the division
 * @param heightCm the height in centimetres
 * @param bodyWeightKg the latest body weight in kilograms
 * @param bodyWeightRecordedAt when that weight was measured
 * @param unitPreference how the app shows weights
 * @param profileVisibility who can see the profile
 * @param hideBodyStats whether age group and weight class are hidden from others
 * @param showOnLeaderboards whether lifts appear on gym leaderboards
 * @param createdAt when the account was created
 * @param followersCount accepted followers
 * @param followingCount lifters the user follows
 * @param friendsCount lifters who follow each other with the user
 * @param pendingFollowRequests requests waiting to be accepted or declined
 */
@Schema(name = "MyProfile")
public record MyProfileResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String email,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String username,
        String displayName,
        String bio,
        String avatarUrl,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate birthDate,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Division division,
        Integer heightCm,
        BigDecimal bodyWeightKg,
        Instant bodyWeightRecordedAt,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UnitPreference unitPreference,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) ProfileVisibility profileVisibility,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean hideBodyStats,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean showOnLeaderboards,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant createdAt,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int followersCount,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int followingCount,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int friendsCount,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int pendingFollowRequests) {

    static MyProfileResponse from(MyProfile p) {
        return new MyProfileResponse(p.id(), p.email(), p.username(), p.displayName(), p.bio(), p.avatarUrl(),
                p.birthDate(), p.division(), p.heightCm(), p.bodyWeightKg(), p.bodyWeightRecordedAt(),
                p.unitPreference(), p.profileVisibility(), p.hideBodyStats(), p.showOnLeaderboards(), p.createdAt(),
                p.counts().followers(), p.counts().following(), p.counts().friends(), p.pendingFollowRequests());
    }
}
