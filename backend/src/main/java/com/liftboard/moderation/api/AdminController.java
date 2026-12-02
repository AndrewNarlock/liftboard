package com.liftboard.moderation.api;

import com.liftboard.common.error.ApiError;
import com.liftboard.common.web.AuthenticatedUser;
import com.liftboard.common.web.ClientInfo;
import com.liftboard.gyms.service.GymSubmissionReview.Decision;
import com.liftboard.gyms.service.GymSubmissionReview.PendingSubmission;
import com.liftboard.moderation.domain.ReportTargetType;
import com.liftboard.moderation.service.ModerationQueue;
import com.liftboard.moderation.service.ModerationQueue.AccountCase;
import com.liftboard.moderation.service.ModerationQueue.AuditPage;
import com.liftboard.moderation.service.ModerationQueue.FlaggedPage;
import com.liftboard.moderation.service.ModerationQueue.Overview;
import com.liftboard.moderation.service.ModerationQueue.QueueItem;
import com.liftboard.moderation.service.ModerationQueue.ReportCase;
import com.liftboard.moderation.service.ModerationService;
import com.liftboard.users.service.AccountModeration.ModeratedAccount;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The admin page's API (docs/PLAN.md section 5.6, docs/adr/0015 and 0016). Every endpoint needs a
 * staff token; the audit log needs the admin role (both enforced in {@code SecurityConfig}). Every
 * action is written to the audit log.
 */
@RestController
@RequestMapping(value = "/api/v1/admin", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Admin", description = "The moderators' admin page. Staff tokens only.")
@Validated
@ApiResponse(responseCode = "401", description = "No valid staff token.",
        content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
@ApiResponse(responseCode = "403", description = "Not allowed with this role.",
        content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
public class AdminController {

    private static final String DEFAULT_LIMIT = "50";

    private final ModerationQueue queue;
    private final ModerationService moderation;

    /**
     * Creates the controller.
     *
     * @param queue what the admin page reads
     * @param moderation what moderators do
     */
    public AdminController(ModerationQueue queue, ModerationService moderation) {
        this.queue = queue;
        this.moderation = moderation;
    }

    /**
     * Counts what waits for a moderator.
     *
     * @return the counts
     */
    @GetMapping("/overview")
    @Operation(operationId = "adminOverview", summary = "What waits for a moderator")
    public Overview overview() {
        return queue.overview();
    }

    /**
     * Lists targets with open reports, the longest-waiting first.
     *
     * @param limit the most rows, 1 to 100
     * @return the queue
     */
    @GetMapping("/reports")
    @Operation(operationId = "adminReportQueue", summary = "The report queue, oldest first")
    public QueueResponse reportQueue(@RequestParam(defaultValue = DEFAULT_LIMIT) int limit) {
        return new QueueResponse(queue.openCases(limit));
    }

    /**
     * Reads one reported target in full.
     *
     * @param type what kind of target
     * @param targetId the target
     * @return the case
     */
    @GetMapping("/reports/{type}/{targetId}")
    @Operation(operationId = "adminReportCase", summary = "One reported post, comment, lift or profile in full")
    public ReportCase reportCase(@PathVariable ReportTargetType type, @PathVariable UUID targetId) {
        return queue.reportCase(type, targetId);
    }

    /**
     * Keeps a reported target as it is and closes its reports.
     *
     * @param user the moderator
     * @param type what kind of target
     * @param targetId the target
     * @param request an optional note
     * @param client the moderator's device
     */
    @PostMapping("/reports/{type}/{targetId}/dismiss")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "adminDismissReports", summary = "Keep it and close its reports",
            description = "A post or comment hidden automatically by reports becomes visible again, and reports can "
                    + "no longer hide it automatically.")
    public void dismiss(AuthenticatedUser user, @PathVariable ReportTargetType type, @PathVariable UUID targetId,
            @Valid @RequestBody(required = false) NoteRequest request, ClientInfo client) {
        moderation.dismissReports(user.id(), type, targetId, note(request), client.ipAddress());
    }

    /**
     * Hides a post.
     *
     * @param user the moderator
     * @param id the post
     * @param request an optional note
     * @param client the moderator's device
     */
    @PostMapping("/posts/{id}/hide")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "adminHidePost", summary = "Hide a post from everyone")
    public void hidePost(AuthenticatedUser user, @PathVariable UUID id,
            @Valid @RequestBody(required = false) NoteRequest request, ClientInfo client) {
        moderation.hidePost(user.id(), id, note(request), client.ipAddress());
    }

    /**
     * Restores a hidden post.
     *
     * @param user the moderator
     * @param id the post
     * @param request an optional note
     * @param client the moderator's device
     */
    @PostMapping("/posts/{id}/restore")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "adminRestorePost", summary = "Make a hidden post visible again")
    public void restorePost(AuthenticatedUser user, @PathVariable UUID id,
            @Valid @RequestBody(required = false) NoteRequest request, ClientInfo client) {
        moderation.restorePost(user.id(), id, note(request), client.ipAddress());
    }

    /**
     * Hides a comment.
     *
     * @param user the moderator
     * @param id the comment
     * @param request an optional note
     * @param client the moderator's device
     */
    @PostMapping("/comments/{id}/hide")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "adminHideComment", summary = "Hide a comment from everyone")
    public void hideComment(AuthenticatedUser user, @PathVariable UUID id,
            @Valid @RequestBody(required = false) NoteRequest request, ClientInfo client) {
        moderation.hideComment(user.id(), id, note(request), client.ipAddress());
    }

    /**
     * Restores a hidden comment.
     *
     * @param user the moderator
     * @param id the comment
     * @param request an optional note
     * @param client the moderator's device
     */
    @PostMapping("/comments/{id}/restore")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "adminRestoreComment", summary = "Make a hidden comment visible again")
    public void restoreComment(AuthenticatedUser user, @PathVariable UUID id,
            @Valid @RequestBody(required = false) NoteRequest request, ClientInfo client) {
        moderation.restoreComment(user.id(), id, note(request), client.ipAddress());
    }

    /**
     * Lists flagged lifts.
     *
     * @param cursor where the previous page ended
     * @param limit the most rows
     * @return one page
     */
    @GetMapping("/lifts/flagged")
    @Operation(operationId = "adminFlaggedLifts", summary = "Lifts logged far from their gym, not yet checked")
    public FlaggedPage flaggedLifts(@RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = DEFAULT_LIMIT) int limit) {
        return queue.flaggedLifts(cursor, limit);
    }

    /**
     * Removes a lift from every board.
     *
     * @param user the moderator
     * @param id the lift
     * @param request an optional note
     * @param client the moderator's device
     */
    @PostMapping("/lifts/{id}/remove")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "adminRemoveLift", summary = "Remove a fake lift from every board",
            description = "The lift is deleted; its record post goes with it. The lifter is told.")
    public void removeLift(AuthenticatedUser user, @PathVariable UUID id,
            @Valid @RequestBody(required = false) NoteRequest request, ClientInfo client) {
        moderation.removeLift(user.id(), id, note(request), client.ipAddress());
    }

    /**
     * Keeps a flagged or reported lift.
     *
     * @param user the moderator
     * @param id the lift
     * @param request an optional note
     * @param client the moderator's device
     */
    @PostMapping("/lifts/{id}/keep")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "adminKeepLift", summary = "Keep a flagged or reported lift")
    public void keepLift(AuthenticatedUser user, @PathVariable UUID id,
            @Valid @RequestBody(required = false) NoteRequest request, ClientInfo client) {
        moderation.keepLift(user.id(), id, note(request), client.ipAddress());
    }

    /**
     * Lists gym suggestions and reports waiting for a moderator.
     *
     * @param limit the most rows
     * @return the submissions
     */
    @GetMapping("/gym-submissions")
    @Operation(operationId = "adminGymSubmissions", summary = "Gym suggestions and reports, oldest first")
    public GymSubmissionsResponse gymSubmissions(@RequestParam(defaultValue = DEFAULT_LIMIT) int limit) {
        return new GymSubmissionsResponse(queue.gymSubmissions(limit));
    }

    /**
     * Approves a gym suggestion or report.
     *
     * @param user the moderator
     * @param id the submission
     * @param client the moderator's device
     * @return what changed on the map
     */
    @PostMapping("/gym-submissions/{id}/approve")
    @Operation(operationId = "adminApproveGymSubmission", summary = "Approve a gym suggestion or report",
            description = "A missing gym is added to the map; a closed, not-a-gym or duplicate report closes the gym; "
                    + "a wrong location or details report is only marked done (fix it in OpenStreetMap).")
    public Decision approveGymSubmission(AuthenticatedUser user, @PathVariable UUID id, ClientInfo client) {
        return moderation.approveGymSubmission(user.id(), id, client.ipAddress());
    }

    /**
     * Rejects a gym suggestion or report.
     *
     * @param user the moderator
     * @param id the submission
     * @param client the moderator's device
     * @return the decision
     */
    @PostMapping("/gym-submissions/{id}/reject")
    @Operation(operationId = "adminRejectGymSubmission", summary = "Reject a gym suggestion or report")
    public Decision rejectGymSubmission(AuthenticatedUser user, @PathVariable UUID id, ClientInfo client) {
        return moderation.rejectGymSubmission(user.id(), id, client.ipAddress());
    }

    /**
     * Finds accounts by the start of their username.
     *
     * @param q the start of a username
     * @return at most 20 accounts
     */
    @GetMapping("/users")
    @Operation(operationId = "adminSearchUsers", summary = "Find accounts by username, banned or not")
    public AccountsResponse searchUsers(@RequestParam @Size(min = 1, max = 20) String q) {
        return new AccountsResponse(queue.searchAccounts(q));
    }

    /**
     * Reads one account.
     *
     * @param id the account
     * @return the account with reports and history
     */
    @GetMapping("/users/{id}")
    @Operation(operationId = "adminUser", summary = "One account with its reports and history")
    public AccountCase user(@PathVariable UUID id) {
        return queue.account(id);
    }

    /**
     * Bans an account.
     *
     * @param user the moderator
     * @param id the account
     * @param request why
     * @param client the moderator's device
     */
    @PostMapping(value = "/users/{id}/ban", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "adminBanUser", summary = "Ban an account",
            description = "Its sessions end at once, it cannot sign in, and its profile, posts, comments and board rows "
                    + "are hidden until the ban is lifted. The person is told by email.")
    public void ban(AuthenticatedUser user, @PathVariable UUID id, @Valid @RequestBody BanRequest request,
            ClientInfo client) {
        moderation.ban(user.id(), id, request.reason(), client.ipAddress());
    }

    /**
     * Lifts a ban.
     *
     * @param user the moderator
     * @param id the account
     * @param request an optional note
     * @param client the moderator's device
     */
    @PostMapping("/users/{id}/unban")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "adminUnbanUser", summary = "Lift a ban")
    public void unban(AuthenticatedUser user, @PathVariable UUID id,
            @Valid @RequestBody(required = false) NoteRequest request, ClientInfo client) {
        moderation.unban(user.id(), id, note(request), client.ipAddress());
    }

    /**
     * Clears an account's display name, bio and photo.
     *
     * @param user the moderator
     * @param id the account
     * @param request an optional note
     * @param client the moderator's device
     */
    @PostMapping("/users/{id}/clear-profile")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "adminClearProfile", summary = "Clear an account's display name, bio and photo")
    public void clearProfile(AuthenticatedUser user, @PathVariable UUID id,
            @Valid @RequestBody(required = false) NoteRequest request, ClientInfo client) {
        moderation.clearProfile(user.id(), id, note(request), client.ipAddress());
    }

    /**
     * Reads the audit log. Admins only.
     *
     * @param cursor where the previous page ended
     * @param limit the most rows
     * @return one page
     */
    @GetMapping("/audit-log")
    @Operation(operationId = "adminAuditLog", summary = "The audit log, newest first (admins only)")
    public AuditPage auditLog(@RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = DEFAULT_LIMIT) int limit) {
        return queue.auditLog(cursor, limit);
    }

    private static String note(NoteRequest request) {
        return request == null ? null : request.note();
    }

    /**
     * An optional note for the audit log.
     *
     * @param note up to 500 characters
     */
    @Schema(name = "AdminNoteRequest")
    public record NoteRequest(@Size(max = 500) String note) {
    }

    /**
     * Why an account is banned.
     *
     * @param reason up to 500 characters; never shown to other users
     */
    @Schema(name = "AdminBanRequest")
    public record BanRequest(@NotBlank @Size(max = 500) String reason) {
    }

    /**
     * The report queue.
     *
     * @param items the longest-waiting first
     */
    @Schema(name = "AdminReportQueue")
    public record QueueResponse(List<QueueItem> items) {
    }

    /**
     * Gym submissions waiting.
     *
     * @param items oldest first
     */
    @Schema(name = "AdminGymSubmissions")
    public record GymSubmissionsResponse(List<PendingSubmission> items) {
    }

    /**
     * Accounts found.
     *
     * @param items in username order
     */
    @Schema(name = "AdminAccounts")
    public record AccountsResponse(List<ModeratedAccount> items) {
    }
}
