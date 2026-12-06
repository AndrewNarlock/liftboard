package com.liftboard.notifications.api;

import com.liftboard.common.error.ApiError;
import com.liftboard.common.web.AuthenticatedUser;
import com.liftboard.notifications.domain.ContentKind;
import com.liftboard.notifications.domain.NotificationType;
import com.liftboard.notifications.domain.PushPlatform;
import com.liftboard.notifications.service.NotificationService;
import com.liftboard.notifications.service.NotificationService.InboxPage;
import com.liftboard.notifications.service.NotificationService.NotificationItem;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The caller's notifications, push switches and push devices (docs/PLAN.md sections 5.3 and 14.7,
 * docs/adr/0017).
 */
@RestController
@RequestMapping(value = "/api/v1/notifications", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Notifications", description = "In-app notifications and push settings")
@Validated
public class NotificationController {

    private final NotificationService notifications;

    /**
     * Creates the controller.
     *
     * @param notifications the caller's notifications
     */
    public NotificationController(NotificationService notifications) {
        this.notifications = notifications;
    }

    /**
     * Lists the caller's notifications.
     *
     * @param caller the caller
     * @param cursor where the previous page ended
     * @param limit notifications per page
     * @return one page
     */
    @GetMapping
    @Operation(operationId = "getNotifications", summary = "My notifications",
            description = "Newest first, 30 per page. Notifications from people since blocked, banned or deleted are "
                    + "left out.")
    @ApiResponse(responseCode = "200", description = "One page.")
    @ApiResponse(responseCode = "400", description = "The cursor or limit is not valid.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public InboxResponse inbox(AuthenticatedUser caller,
            @Parameter(description = "From the previous page's `nextCursor`") @RequestParam(required = false) String cursor,
            @Parameter(description = "1 to 50, default 30") @RequestParam(required = false) Integer limit) {
        return InboxResponse.from(notifications.inbox(caller.id(), cursor, limit));
    }

    /**
     * Counts the caller's unread notifications.
     *
     * @param caller the caller
     * @return the count
     */
    @GetMapping("/unread-count")
    @Operation(operationId = "getUnreadNotificationCount", summary = "How many notifications I have not seen")
    public UnreadCountResponse unreadCount(AuthenticatedUser caller) {
        return new UnreadCountResponse(notifications.unreadCount(caller.id()));
    }

    /**
     * Marks all the caller's notifications read.
     *
     * @param caller the caller
     */
    @PostMapping("/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "markNotificationsRead", summary = "Mark all my notifications read")
    @ApiResponse(responseCode = "204", description = "Done.")
    public void markRead(AuthenticatedUser caller) {
        notifications.markAllRead(caller.id());
    }

    /**
     * Reads the caller's push switches.
     *
     * @param caller the caller
     * @return the switches
     */
    @GetMapping("/settings")
    @Operation(operationId = "getNotificationSettings", summary = "My push switches",
            description = "One switch per type. Moderation notices are always on and not listed.")
    public SettingsResponse settings(AuthenticatedUser caller) {
        return SettingsResponse.from(notifications.settings(caller.id()));
    }

    /**
     * Changes some of the caller's push switches.
     *
     * @param caller the caller
     * @param request the switches to change
     * @return all switches afterwards
     */
    @PutMapping(value = "/settings", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "updateNotificationSettings", summary = "Change my push switches",
            description = "Only the types listed change.")
    @ApiResponse(responseCode = "200", description = "All switches afterwards.")
    @ApiResponse(responseCode = "400", description = "A type cannot be switched off.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public SettingsResponse changeSettings(AuthenticatedUser caller, @Valid @RequestBody SettingsRequest request) {
        Map<NotificationType, Boolean> changes = new EnumMap<>(NotificationType.class);
        request.settings().forEach(s -> changes.put(s.type(), s.push()));
        return SettingsResponse.from(notifications.changeSettings(caller.id(), changes));
    }

    /**
     * Registers the caller's device for pushes.
     *
     * @param caller the caller
     * @param request the device's Expo push token
     */
    @PostMapping(value = "/devices", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "registerPushDevice", summary = "Get pushes on this device",
            description = "Registering the same token again just keeps it fresh. A token another account registered "
                    + "before moves to the caller.")
    @ApiResponse(responseCode = "204", description = "Registered.")
    @ApiResponse(responseCode = "400", description = "Not an Expo push token.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public void registerDevice(AuthenticatedUser caller, @Valid @RequestBody DeviceRequest request) {
        notifications.registerDevice(caller.id(), request.token(), request.platform());
    }

    /**
     * Stops pushes to one of the caller's devices.
     *
     * @param caller the caller
     * @param token the device's Expo push token
     */
    @DeleteMapping("/devices")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "unregisterPushDevice", summary = "Stop pushes on this device",
            description = "Call before signing out. An unknown token is ignored.")
    @ApiResponse(responseCode = "204", description = "Done.")
    public void unregisterDevice(AuthenticatedUser caller,
            @Parameter(description = "The device's Expo push token") @RequestParam @Size(max = 200) String token) {
        notifications.unregisterDevice(caller.id(), token);
    }

    /**
     * Who did it.
     *
     * @param username their username
     * @param displayName their display name
     * @param avatarUrl a short-lived avatar URL; may be relative to the API base URL
     */
    @Schema(name = "NotificationActor")
    public record ActorResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String username,
            String displayName,
            String avatarUrl) {
    }

    /**
     * One notification. The app writes the sentence from the type.
     *
     * @param id the notification
     * @param type what it is about
     * @param actor who did it; absent for moderation notices
     * @param postId the post (likes, comments)
     * @param commentId the comment (comments)
     * @param commentPreview the comment's text (comments)
     * @param gymId the gym (passed on a board)
     * @param gymName the gym's name (passed on a board)
     * @param liftType the lift (passed on a board)
     * @param contentKind what a moderator removed (moderation notices)
     * @param createdAt when it happened
     * @param read whether I have seen it
     * @param achievementKey the achievement I earned (achievements)
     * @param achievementName the badge's name (achievements)
     */
    @Schema(name = "Notification")
    public record NotificationResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) NotificationType type,
            ActorResponse actor,
            UUID postId,
            UUID commentId,
            String commentPreview,
            UUID gymId,
            String gymName,
            @Schema(allowableValues = {"SQUAT", "BENCH", "DEADLIFT"}) String liftType,
            ContentKind contentKind,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant createdAt,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean read,
            String achievementKey,
            String achievementName) {

        static NotificationResponse from(NotificationItem n) {
            ActorResponse actor = n.actor() == null ? null
                    : new ActorResponse(n.actor().username(), n.actor().displayName(), n.actor().avatarUrl());
            return new NotificationResponse(n.id(), n.type(), actor, n.postId(), n.commentId(), n.commentPreview(),
                    n.gymId(), n.gymName(), n.liftType(), n.contentKind(), n.createdAt(), n.read(), n.achievementKey(),
                    n.achievementName());
        }
    }

    /**
     * One page of notifications.
     *
     * @param items newest first
     * @param nextCursor pass as {@code cursor} for the next page; absent on the last page
     * @param unreadCount unread notifications in total
     */
    @Schema(name = "NotificationPage")
    public record InboxResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<NotificationResponse> items,
            String nextCursor,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long unreadCount) {

        static InboxResponse from(InboxPage page) {
            return new InboxResponse(page.items().stream().map(NotificationResponse::from).toList(),
                    page.nextCursor(), page.unreadCount());
        }
    }

    /**
     * The unread count.
     *
     * @param count unread notifications
     */
    @Schema(name = "UnreadNotificationCount")
    public record UnreadCountResponse(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) long count) {
    }

    /**
     * One push switch.
     *
     * @param type the notification type
     * @param push whether pushes of this type are on
     */
    @Schema(name = "NotificationSetting")
    public record SettingItem(
            @NotNull @Schema(requiredMode = Schema.RequiredMode.REQUIRED) NotificationType type,
            @NotNull @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Boolean push) {
    }

    /**
     * Push switches.
     *
     * @param settings one per type
     */
    @Schema(name = "NotificationSettings")
    public record SettingsResponse(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<SettingItem> settings) {

        static SettingsResponse from(Map<NotificationType, Boolean> settings) {
            return new SettingsResponse(settings.entrySet().stream()
                    .map(e -> new SettingItem(e.getKey(), e.getValue())).toList());
        }
    }

    /**
     * Push switches to change.
     *
     * @param settings the types to change; others stay as they are
     */
    @Schema(name = "NotificationSettingsRequest")
    public record SettingsRequest(@NotNull @Size(min = 1, max = 20) List<@Valid @NotNull SettingItem> settings) {
    }

    /**
     * A device to get pushes on.
     *
     * @param token the Expo push token, for example {@code ExponentPushToken[xxxx]}
     * @param platform Android or iOS
     */
    @Schema(name = "PushDeviceRequest")
    public record DeviceRequest(
            @NotBlank @Size(max = 200) String token,
            @NotNull PushPlatform platform) {

        /** Never prints the token. */
        @Override
        public String toString() {
            return "DeviceRequest[platform=" + platform + "]";
        }
    }
}
