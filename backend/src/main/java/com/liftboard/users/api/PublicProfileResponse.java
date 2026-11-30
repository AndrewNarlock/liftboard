package com.liftboard.users.api;

import com.liftboard.users.domain.Division;
import com.liftboard.users.service.ProfileViews.PublicProfile;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/**
 * Another user's profile as the caller may see it. Never includes email, birth date, height or
 * weight.
 *
 * @param username the username
 * @param displayName the display name
 * @param avatarUrl a short-lived signed URL of the avatar; may be relative to the API base URL
 * @param bio the bio; absent when the profile is private to the caller
 * @param division the division; absent when the profile is private to the caller
 * @param isPrivate whether the caller sees only the limited profile (a followers-only profile they
 *     do not follow)
 * @param isSelf whether this is the caller's own profile
 * @param memberSince when the account was created
 * @param followersCount accepted followers
 * @param followingCount lifters this lifter follows
 * @param friendsCount lifters who follow each other with this lifter
 * @param relationship how the caller and this lifter are connected, for the Follow button
 */
@Schema(name = "PublicProfile")
public record PublicProfileResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String username,
        String displayName,
        String avatarUrl,
        String bio,
        Division division,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean isPrivate,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean isSelf,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant memberSince,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int followersCount,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int followingCount,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int friendsCount,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) RelationshipResponse relationship) {

    static PublicProfileResponse from(PublicProfile p) {
        return new PublicProfileResponse(p.username(), p.displayName(), p.avatarUrl(), p.bio(), p.division(),
                p.isPrivate(), p.isSelf(), p.memberSince(), p.counts().followers(), p.counts().following(),
                p.counts().friends(), RelationshipResponse.from(p.relationship()));
    }
}
