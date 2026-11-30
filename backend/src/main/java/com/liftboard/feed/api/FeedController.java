package com.liftboard.feed.api;

import com.liftboard.common.error.ApiError;
import com.liftboard.common.web.AuthenticatedUser;
import com.liftboard.feed.api.FeedRequests.CreateCommentRequest;
import com.liftboard.feed.api.FeedRequests.CreatePostRequest;
import com.liftboard.feed.api.FeedResponses.CommentPageResponse;
import com.liftboard.feed.api.FeedResponses.CommentResponse;
import com.liftboard.feed.api.FeedResponses.PostPageResponse;
import com.liftboard.feed.api.FeedResponses.PostResponse;
import com.liftboard.feed.api.FeedResponses.SuggestionsResponse;
import com.liftboard.feed.domain.FeedTab;
import com.liftboard.feed.service.EngagementService;
import com.liftboard.feed.service.FeedService;
import com.liftboard.feed.service.PostService;
import com.liftboard.feed.service.SuggestionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The feed, posts, likes, comments and follow suggestions (docs/PLAN.md sections 5.5 and 14.5).
 * Every list is cursor-paginated. A post the caller may not see answers 404, exactly like a post
 * that does not exist.
 */
@RestController
@RequestMapping(value = "/api/v1", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Feed", description = "The feed, posts, likes, comments and follow suggestions")
@SecurityRequirement(name = "bearer")
@Validated
public class FeedController {

    private final FeedService feed;
    private final PostService posts;
    private final EngagementService engagement;
    private final SuggestionService suggestions;

    /**
     * Creates the controller.
     *
     * @param feed the feed tabs
     * @param posts posts
     * @param engagement likes and comments
     * @param suggestions follow suggestions
     */
    public FeedController(FeedService feed, PostService posts, EngagementService engagement,
            SuggestionService suggestions) {
        this.feed = feed;
        this.posts = posts;
        this.engagement = engagement;
        this.suggestions = suggestions;
    }

    /**
     * Reads one page of a feed tab.
     *
     * @param caller the signed-in user
     * @param tab which tab
     * @param latitude for Nearby, the phone's latitude
     * @param longitude for Nearby, the phone's longitude
     * @param cursor where the previous page ended
     * @param limit posts per page
     * @return one page
     */
    @GetMapping("/feed")
    @Operation(operationId = "getFeed", summary = "Read the feed",
            description = "FOLLOWING: my posts and those of lifters I follow. FRIENDS: mine and my friends'. NEARBY: "
                    + "posts about gyms within 25 km of the location sent (never stored), or of the gym of my latest "
                    + "lift when none is sent. Newest first, 20 per page.")
    @ApiResponse(responseCode = "200", description = "One page.")
    @ApiResponse(responseCode = "400", description = "The location, cursor or limit is not valid.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public PostPageResponse feed(AuthenticatedUser caller,
            @RequestParam(defaultValue = "FOLLOWING") FeedTab tab,
            @Parameter(description = "Nearby only; with `longitude`") @RequestParam(required = false)
            @DecimalMin("-90") @DecimalMax("90") Double latitude,
            @Parameter(description = "Nearby only; with `latitude`") @RequestParam(required = false)
            @DecimalMin("-180") @DecimalMax("180") Double longitude,
            @Parameter(description = "From the previous page's `nextCursor`") @RequestParam(required = false) String cursor,
            @Parameter(description = "1 to 50, default 20") @RequestParam(required = false) Integer limit) {
        return PostPageResponse.from(feed.page(caller.id(), tab, latitude, longitude, cursor, limit));
    }

    /**
     * Makes a post.
     *
     * @param caller the signed-in user
     * @param request the post
     * @return the new post
     */
    @PostMapping(value = "/posts", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "createPost", summary = "Post a lift or a text and photo",
            description = "With `liftId`, posts one of my lifts with the rank it reached at its gym. Without, a text "
                    + "post with a body, a photo (upload with purpose POST_PHOTO first) or both. At most 30 a day.")
    @ApiResponse(responseCode = "201", description = "The new post.")
    @ApiResponse(responseCode = "400", description = "A value was not accepted, or the photo is not an acceptable image.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No such lift among mine, gym, or upload.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "This lift was already posted.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "429", description = "The daily limit was reached.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public PostResponse create(AuthenticatedUser caller, @Valid @RequestBody CreatePostRequest request) {
        return PostResponse.from(posts.create(caller.id(), request.toNewPost()));
    }

    /**
     * Returns one post.
     *
     * @param caller the signed-in user
     * @param id the post
     * @return the post
     */
    @GetMapping("/posts/{id}")
    @Operation(operationId = "getPost", summary = "Get a post")
    @ApiResponse(responseCode = "200", description = "The post.")
    @ApiResponse(responseCode = "404", description = "No such post.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public PostResponse post(AuthenticatedUser caller, @PathVariable UUID id) {
        return PostResponse.from(posts.get(caller.id(), id));
    }

    /**
     * Deletes one of the caller's posts.
     *
     * @param caller the signed-in user
     * @param id the post
     */
    @DeleteMapping("/posts/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deletePost", summary = "Delete one of my posts",
            description = "Its likes and comments go with it.")
    @ApiResponse(responseCode = "204", description = "The post was deleted.")
    @ApiResponse(responseCode = "404", description = "No such post among mine.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public void delete(AuthenticatedUser caller, @PathVariable UUID id) {
        posts.delete(caller.id(), id);
    }

    /**
     * Lists a user's posts.
     *
     * @param caller the signed-in user
     * @param username whose posts
     * @param cursor where the previous page ended
     * @param limit posts per page
     * @return one page
     */
    @GetMapping("/users/{username}/posts")
    @Operation(operationId = "getUserPosts", summary = "A lifter's posts",
            description = "Newest first. A followers-only profile shows its posts only to its followers.")
    @ApiResponse(responseCode = "200", description = "One page.")
    @ApiResponse(responseCode = "400", description = "The cursor or limit is not valid.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "The profile is private.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No such lifter.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public PostPageResponse userPosts(AuthenticatedUser caller,
            @PathVariable @Pattern(regexp = "^[A-Za-z0-9_]{3,20}$") String username,
            @Parameter(description = "From the previous page's `nextCursor`") @RequestParam(required = false) String cursor,
            @Parameter(description = "1 to 50, default 20") @RequestParam(required = false) Integer limit) {
        return PostPageResponse.from(posts.byUser(caller.id(), username, cursor, limit));
    }

    /**
     * Likes a post.
     *
     * @param caller the signed-in user
     * @param id the post
     */
    @PostMapping("/posts/{id}/like")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "likePost", summary = "Like a post", description = "Liking it again changes nothing.")
    @ApiResponse(responseCode = "204", description = "Liked.")
    @ApiResponse(responseCode = "404", description = "No such post.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "429", description = "Too many likes in the last hour.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public void like(AuthenticatedUser caller, @PathVariable UUID id) {
        engagement.like(caller.id(), id);
    }

    /**
     * Removes the caller's like.
     *
     * @param caller the signed-in user
     * @param id the post
     */
    @DeleteMapping("/posts/{id}/like")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "unlikePost", summary = "Remove my like")
    @ApiResponse(responseCode = "204", description = "Not liked any more.")
    @ApiResponse(responseCode = "404", description = "No such post.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "429", description = "Too many likes in the last hour.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public void unlike(AuthenticatedUser caller, @PathVariable UUID id) {
        engagement.unlike(caller.id(), id);
    }

    /**
     * Lists a post's comments.
     *
     * @param caller the signed-in user
     * @param id the post
     * @param cursor where the previous page ended
     * @param limit comments per page
     * @return one page
     */
    @GetMapping("/posts/{id}/comments")
    @Operation(operationId = "getComments", summary = "A post's comments", description = "Oldest first.")
    @ApiResponse(responseCode = "200", description = "One page.")
    @ApiResponse(responseCode = "400", description = "The cursor or limit is not valid.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No such post.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public CommentPageResponse comments(AuthenticatedUser caller, @PathVariable UUID id,
            @Parameter(description = "From the previous page's `nextCursor`") @RequestParam(required = false) String cursor,
            @Parameter(description = "1 to 50, default 20") @RequestParam(required = false) Integer limit) {
        return CommentPageResponse.from(engagement.comments(caller.id(), id, cursor, limit));
    }

    /**
     * Writes a comment.
     *
     * @param caller the signed-in user
     * @param id the post
     * @param request the comment
     * @return the new comment
     */
    @PostMapping(value = "/posts/{id}/comments", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "createComment", summary = "Comment on a post")
    @ApiResponse(responseCode = "201", description = "The new comment.")
    @ApiResponse(responseCode = "400", description = "The text is empty or longer than 1,000 characters.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No such post.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "429", description = "Too many comments in the last hour.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public CommentResponse comment(AuthenticatedUser caller, @PathVariable UUID id,
            @Valid @RequestBody CreateCommentRequest request) {
        return CommentResponse.from(engagement.comment(caller.id(), id, request.body()));
    }

    /**
     * Deletes a comment.
     *
     * @param caller the signed-in user
     * @param id the comment
     */
    @DeleteMapping("/comments/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deleteComment", summary = "Delete a comment",
            description = "My own comments, and any comment on my posts.")
    @ApiResponse(responseCode = "204", description = "The comment was deleted.")
    @ApiResponse(responseCode = "404", description = "No such comment I may delete.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public void deleteComment(AuthenticatedUser caller, @PathVariable UUID id) {
        engagement.deleteComment(caller.id(), id);
    }

    /**
     * Suggests lifters to follow.
     *
     * @param caller the signed-in user
     * @return the suggestions
     */
    @GetMapping("/users/suggestions")
    @Operation(operationId = "getFollowSuggestions", summary = "Lifters at my gyms",
            description = "Public lifters who lift at gyms where I have logged lifts and whom I do not follow yet, "
                    + "most lifts there first. At most 20.")
    @ApiResponse(responseCode = "200", description = "The suggestions.")
    public SuggestionsResponse suggestions(AuthenticatedUser caller) {
        return SuggestionsResponse.from(suggestions.suggest(caller.id()));
    }
}
