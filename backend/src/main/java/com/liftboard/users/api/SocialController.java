package com.liftboard.users.api;

import com.liftboard.common.error.ApiError;
import com.liftboard.common.web.AuthenticatedUser;
import com.liftboard.users.api.PeopleResponses.PeoplePageResponse;
import com.liftboard.users.api.PeopleResponses.PeopleSearchResponse;
import com.liftboard.users.service.BlockService;
import com.liftboard.users.service.FollowService;
import com.liftboard.users.service.PeopleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Follows, follow requests, friends, blocks and finding people (docs/PLAN.md section 14). Lifters
 * are named by username, as everywhere else in the API. A lifter in a block with the caller, in
 * either direction, answers 404 like an unknown one.
 */
@RestController
@RequestMapping(value = "/api/v1/users", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Social", description = "Follow, follow requests, friends, blocks and people search")
@SecurityRequirement(name = "bearer")
@Validated
public class SocialController {

    private static final String USERNAME = "^[A-Za-z0-9_]{3,20}$";

    private final FollowService follows;
    private final BlockService blocks;
    private final PeopleService people;

    /**
     * Creates the controller.
     *
     * @param follows follows and requests
     * @param blocks blocks
     * @param people lists and search
     */
    public SocialController(FollowService follows, BlockService blocks, PeopleService people) {
        this.follows = follows;
        this.blocks = blocks;
        this.people = people;
    }

    /**
     * Follows a lifter, or asks to.
     *
     * @param caller the signed-in user
     * @param username whom to follow
     * @return the relationship afterwards
     */
    @PostMapping("/{username}/follow")
    @Operation(operationId = "follow", summary = "Follow a lifter",
            description = "Follows a public profile at once; sends a request to a followers-only one. Doing it again "
                    + "changes nothing. At most 200 follows and 50 requests a day.")
    @ApiResponse(responseCode = "200", description = "The relationship afterwards.")
    @ApiResponse(responseCode = "400", description = "That is the caller.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No such lifter.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "A request to this lifter was declined less than 30 days ago.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "429", description = "The daily limit was reached.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public RelationshipResponse follow(AuthenticatedUser caller, @PathVariable @Pattern(regexp = USERNAME) String username) {
        return RelationshipResponse.from(follows.follow(caller.id(), username));
    }

    /**
     * Unfollows a lifter, or withdraws a request.
     *
     * @param caller the signed-in user
     * @param username whom to unfollow
     * @return the relationship afterwards
     */
    @DeleteMapping("/{username}/follow")
    @Operation(operationId = "unfollow", summary = "Unfollow a lifter or withdraw a request",
            description = "The other lifter is not told.")
    @ApiResponse(responseCode = "200", description = "The relationship afterwards.")
    @ApiResponse(responseCode = "404", description = "No such lifter.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public RelationshipResponse unfollow(AuthenticatedUser caller,
            @PathVariable @Pattern(regexp = USERNAME) String username) {
        return RelationshipResponse.from(follows.unfollow(caller.id(), username));
    }

    /**
     * Returns how the caller and a lifter are connected.
     *
     * @param caller the signed-in user
     * @param username the lifter
     * @return the relationship
     */
    @GetMapping("/{username}/relationship")
    @Operation(operationId = "getRelationship", summary = "How I am connected to a lifter",
            description = "Following, followed by, friends, and whether I blocked them. The profile response "
                    + "includes the same object.")
    @ApiResponse(responseCode = "200", description = "The relationship.")
    @ApiResponse(responseCode = "404", description = "No such lifter.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public RelationshipResponse relationship(AuthenticatedUser caller,
            @PathVariable @Pattern(regexp = USERNAME) String username) {
        return RelationshipResponse.from(follows.relationship(caller.id(), username));
    }

    /**
     * Lists a lifter's followers.
     *
     * @param caller the signed-in user
     * @param username whose followers
     * @param cursor where the previous page ended
     * @param limit rows per page
     * @return one page
     */
    @GetMapping("/{username}/followers")
    @Operation(operationId = "getFollowers", summary = "A lifter's followers",
            description = "Newest first. A followers-only profile shows this list only to its followers.")
    @ApiResponse(responseCode = "200", description = "One page.")
    @ApiResponse(responseCode = "400", description = "The cursor or limit is not valid.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "The profile is private.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No such lifter.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public PeoplePageResponse followers(AuthenticatedUser caller,
            @PathVariable @Pattern(regexp = USERNAME) String username,
            @Parameter(description = "From the previous page's `nextCursor`") @RequestParam(required = false) String cursor,
            @Parameter(description = "1 to 50, default 20") @RequestParam(required = false) Integer limit) {
        return PeoplePageResponse.from(people.followers(caller.id(), username, cursor, limit));
    }

    /**
     * Lists the lifters someone follows.
     *
     * @param caller the signed-in user
     * @param username whose follows
     * @param cursor where the previous page ended
     * @param limit rows per page
     * @return one page
     */
    @GetMapping("/{username}/following")
    @Operation(operationId = "getFollowing", summary = "Lifters a lifter follows",
            description = "Newest first. A followers-only profile shows this list only to its followers.")
    @ApiResponse(responseCode = "200", description = "One page.")
    @ApiResponse(responseCode = "400", description = "The cursor or limit is not valid.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "The profile is private.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No such lifter.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public PeoplePageResponse following(AuthenticatedUser caller,
            @PathVariable @Pattern(regexp = USERNAME) String username,
            @Parameter(description = "From the previous page's `nextCursor`") @RequestParam(required = false) String cursor,
            @Parameter(description = "1 to 50, default 20") @RequestParam(required = false) Integer limit) {
        return PeoplePageResponse.from(people.following(caller.id(), username, cursor, limit));
    }

    /**
     * Lists the caller's friends.
     *
     * @param caller the signed-in user
     * @param cursor where the previous page ended
     * @param limit rows per page
     * @return one page
     */
    @GetMapping("/me/friends")
    @Operation(operationId = "getMyFriends", summary = "My friends",
            description = "Lifters I follow who follow me back. Newest follow first.")
    @ApiResponse(responseCode = "200", description = "One page.")
    @ApiResponse(responseCode = "400", description = "The cursor or limit is not valid.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public PeoplePageResponse friends(AuthenticatedUser caller,
            @Parameter(description = "From the previous page's `nextCursor`") @RequestParam(required = false) String cursor,
            @Parameter(description = "1 to 50, default 20") @RequestParam(required = false) Integer limit) {
        return PeoplePageResponse.from(people.friends(caller.id(), cursor, limit));
    }

    /**
     * Lists requests to follow the caller.
     *
     * @param caller the signed-in user
     * @param cursor where the previous page ended
     * @param limit rows per page
     * @return one page
     */
    @GetMapping("/me/follow-requests")
    @Operation(operationId = "getMyFollowRequests", summary = "Requests to follow me", description = "Newest first.")
    @ApiResponse(responseCode = "200", description = "One page.")
    @ApiResponse(responseCode = "400", description = "The cursor or limit is not valid.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public PeoplePageResponse followRequests(AuthenticatedUser caller,
            @Parameter(description = "From the previous page's `nextCursor`") @RequestParam(required = false) String cursor,
            @Parameter(description = "1 to 50, default 20") @RequestParam(required = false) Integer limit) {
        return PeoplePageResponse.from(people.requests(caller.id(), cursor, limit));
    }

    /**
     * Accepts a request to follow the caller.
     *
     * @param caller the signed-in user
     * @param username who asked
     */
    @PostMapping("/me/follow-requests/{username}/accept")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "acceptFollowRequest", summary = "Accept a follow request")
    @ApiResponse(responseCode = "204", description = "They now follow me.")
    @ApiResponse(responseCode = "404", description = "No such request.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public void accept(AuthenticatedUser caller, @PathVariable @Pattern(regexp = USERNAME) String username) {
        follows.acceptRequest(caller.id(), username);
    }

    /**
     * Declines a request to follow the caller.
     *
     * @param caller the signed-in user
     * @param username who asked
     */
    @PostMapping("/me/follow-requests/{username}/decline")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "declineFollowRequest", summary = "Decline a follow request",
            description = "They are not told, and cannot ask again for 30 days.")
    @ApiResponse(responseCode = "204", description = "The request was declined.")
    @ApiResponse(responseCode = "404", description = "No such request.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public void decline(AuthenticatedUser caller, @PathVariable @Pattern(regexp = USERNAME) String username) {
        follows.declineRequest(caller.id(), username);
    }

    /**
     * Removes one of the caller's followers.
     *
     * @param caller the signed-in user
     * @param username the follower
     */
    @DeleteMapping("/me/followers/{username}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "removeFollower", summary = "Remove one of my followers",
            description = "They are not told.")
    @ApiResponse(responseCode = "204", description = "They no longer follow me.")
    @ApiResponse(responseCode = "404", description = "No such lifter.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public void removeFollower(AuthenticatedUser caller, @PathVariable @Pattern(regexp = USERNAME) String username) {
        follows.removeFollower(caller.id(), username);
    }

    /**
     * Blocks a lifter.
     *
     * @param caller the signed-in user
     * @param username whom to block
     */
    @PostMapping("/{username}/block")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "block", summary = "Block a lifter",
            description = "Removes follows both ways and hides each of us from the other everywhere. Our names still "
                    + "show on gym boards, but neither can open the other's profile. They are not told.")
    @ApiResponse(responseCode = "204", description = "Blocked.")
    @ApiResponse(responseCode = "400", description = "That is the caller.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No such lifter.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public void block(AuthenticatedUser caller, @PathVariable @Pattern(regexp = USERNAME) String username) {
        blocks.block(caller.id(), username);
    }

    /**
     * Unblocks a lifter.
     *
     * @param caller the signed-in user
     * @param username whom to unblock
     */
    @DeleteMapping("/{username}/block")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "unblock", summary = "Unblock a lifter",
            description = "Follows removed by the block do not come back.")
    @ApiResponse(responseCode = "204", description = "Unblocked.")
    @ApiResponse(responseCode = "404", description = "No such lifter.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public void unblock(AuthenticatedUser caller, @PathVariable @Pattern(regexp = USERNAME) String username) {
        blocks.unblock(caller.id(), username);
    }

    /**
     * Lists the lifters the caller blocked.
     *
     * @param caller the signed-in user
     * @param cursor where the previous page ended
     * @param limit rows per page
     * @return one page
     */
    @GetMapping("/me/blocks")
    @Operation(operationId = "getMyBlocks", summary = "Lifters I blocked", description = "Newest first.")
    @ApiResponse(responseCode = "200", description = "One page.")
    @ApiResponse(responseCode = "400", description = "The cursor or limit is not valid.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public PeoplePageResponse blocked(AuthenticatedUser caller,
            @Parameter(description = "From the previous page's `nextCursor`") @RequestParam(required = false) String cursor,
            @Parameter(description = "1 to 50, default 20") @RequestParam(required = false) Integer limit) {
        return PeoplePageResponse.from(people.blocked(caller.id(), cursor, limit));
    }

    /**
     * Finds lifters by part of a username or display name.
     *
     * @param caller the signed-in user
     * @param q what was typed
     * @return the best matches
     */
    @GetMapping("/search")
    @Operation(operationId = "searchPeople", summary = "Find lifters by name",
            description = "Public profiles, plus lifters I already follow. Best matches first, at most 20.")
    @ApiResponse(responseCode = "200", description = "The matches.")
    @ApiResponse(responseCode = "400", description = "The text is shorter than 2 or longer than 30 characters.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public PeopleSearchResponse search(AuthenticatedUser caller,
            @Parameter(description = "Part of a username or display name, 2 to 30 characters") @RequestParam String q) {
        return PeopleSearchResponse.from(people.search(caller.id(), q));
    }
}
