package com.liftboard.users.api;

import com.liftboard.users.domain.FollowState;
import com.liftboard.users.domain.Relationship;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * How the caller and another lifter are connected, for the Follow button (Follow, Requested,
 * Following, Friends). Never says whether the other lifter blocked the caller: in that case the API
 * answers 404 instead.
 *
 * @param following the caller's follow of this lifter
 * @param followedBy this lifter's follow of the caller
 * @param friends whether they follow each other
 * @param blocking whether the caller blocked this lifter
 */
@Schema(name = "Relationship")
public record RelationshipResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) FollowState following,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) FollowState followedBy,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean friends,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean blocking) {

    static RelationshipResponse from(Relationship r) {
        return new RelationshipResponse(r.following(), r.followedBy(), r.friends(), r.blocking());
    }
}
