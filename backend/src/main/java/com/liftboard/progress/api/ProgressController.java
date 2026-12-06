package com.liftboard.progress.api;

import com.liftboard.common.error.ApiError;
import com.liftboard.common.web.AuthenticatedUser;
import com.liftboard.progress.domain.AchievementCategory;
import com.liftboard.progress.domain.BadgeTier;
import com.liftboard.progress.domain.Goal;
import com.liftboard.progress.service.ProgressService;
import com.liftboard.progress.service.ProgressService.AchievementView;
import com.liftboard.progress.service.ProgressService.AchievementsPage;
import com.liftboard.progress.service.ProgressService.LevelView;
import com.liftboard.progress.service.ProgressService.MyProgress;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Levels, XP and achievements (docs/PLAN.md section 18, docs/adr/0021). The client never sends XP
 * or says it earned something; it only reads, picks its showcase and sends its time zone.
 */
@RestController
@RequestMapping(value = "/api/v1/users", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Progress", description = "Levels, XP, achievements and the badge showcase")
@Validated
public class ProgressController {

    private final ProgressService progress;

    /**
     * Creates the controller.
     *
     * @param progress levels and achievements
     */
    public ProgressController(ProgressService progress) {
        this.progress = progress;
    }

    /**
     * Reads the caller's level and anything new to celebrate.
     *
     * @param caller the caller
     * @return the progress
     */
    @GetMapping("/me/progress")
    @Operation(operationId = "getMyProgress", summary = "My level, and new badges and level-ups to show",
            description = "Call after logging a lift: the XP and badges are worked out right after the lift is saved. "
                    + "Mark them shown with `POST /users/me/progress/seen`.")
    public ProgressResponse mine(AuthenticatedUser caller) {
        return ProgressResponse.from(progress.mine(caller.id()));
    }

    /**
     * Marks every new badge and level-up as shown.
     *
     * @param caller the caller
     */
    @PostMapping("/me/progress/seen")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "markProgressSeen", summary = "Mark my new badges and level-ups as shown")
    @ApiResponse(responseCode = "204", description = "Done.")
    public void markSeen(AuthenticatedUser caller) {
        progress.markSeen(caller.id());
    }

    /**
     * Saves the phone's time zone.
     *
     * @param caller the caller
     * @param request the zone
     */
    @PutMapping(value = "/me/time-zone", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "setMyTimeZone", summary = "Set my time zone",
            description = "Decides my local days and weeks for daily XP limits, streaks and time-of-day badges. "
                    + "The app sends the phone's zone when it starts.")
    @ApiResponse(responseCode = "204", description = "Saved.")
    @ApiResponse(responseCode = "400", description = "Not a known IANA time zone.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public void setTimeZone(AuthenticatedUser caller, @Valid @RequestBody TimeZoneRequest request) {
        progress.setTimeZone(caller.id(), request.timeZone());
    }

    /**
     * Reads someone's achievements page.
     *
     * @param caller the caller
     * @param username whose page
     * @return the page
     */
    @GetMapping("/{username}/achievements")
    @Operation(operationId = "getAchievements", summary = "Someone's level, showcase and badges",
            description = "On my own page every achievement is listed, with how far along I am; secret ones are "
                    + "masked until earned. On someone else's page only earned badges are listed, and only if I may "
                    + "see their activity (public profile, or I follow them); otherwise just the level.")
    @ApiResponse(responseCode = "200", description = "The page.")
    @ApiResponse(responseCode = "404", description = "No such user, or one of us blocked the other.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public AchievementsResponse achievements(AuthenticatedUser caller, @PathVariable @Size(max = 20) String username) {
        return AchievementsResponse.from(progress.page(caller.id(), username));
    }

    /**
     * Replaces the caller's showcase.
     *
     * @param caller the caller
     * @param request the badges to show
     * @return the caller's page afterwards
     */
    @PutMapping(value = "/me/showcase", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "setShowcase", summary = "Pick the badges shown under my name",
            description = "Up to 3 earned badges, in the order to show them. An empty list clears the showcase.")
    @ApiResponse(responseCode = "200", description = "My page afterwards.")
    @ApiResponse(responseCode = "400", description = "More than 3, a repeat, or a badge I have not earned.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public AchievementsResponse setShowcase(AuthenticatedUser caller, @Valid @RequestBody ShowcaseRequest request) {
        return AchievementsResponse.from(progress.setShowcase(caller.id(), request.keys()));
    }

    /**
     * The phone's time zone.
     *
     * @param timeZone an IANA zone, such as {@code America/Chicago}
     */
    @Schema(name = "TimeZoneRequest")
    public record TimeZoneRequest(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "America/Chicago")
            @NotBlank @Size(max = 64) String timeZone) {
    }

    /**
     * The badges to show under my name.
     *
     * @param keys up to 3 achievement keys
     */
    @Schema(name = "ShowcaseRequest")
    public record ShowcaseRequest(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull @Size(max = 3)
            List<@NotBlank @Size(max = 40) String> keys) {
    }

    /**
     * A level.
     *
     * @param level 1 to 999
     * @param totalXp the XP total
     * @param levelStartXp the total at which this level began
     * @param nextLevelXp the total at which the next level begins; absent at level 999
     */
    @Schema(name = "Level")
    public record LevelResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int level,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long totalXp,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long levelStartXp,
            Long nextLevelXp) {

        static LevelResponse from(LevelView v) {
            return new LevelResponse(v.level(), v.totalXp(), v.levelStartXp(), v.nextLevelXp());
        }
    }

    /**
     * How far along I am toward a badge.
     *
     * @param current where I am now
     * @param target what the badge needs
     * @param unit {@code COUNT}, {@code KG} (show in my unit) or {@code DONE} (0 or 1)
     */
    @Schema(name = "AchievementGoal")
    public record GoalResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double current,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double target,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Goal.Unit unit) {

        static GoalResponse from(Goal goal) {
            return goal == null ? null
                    : new GoalResponse(goal.current().doubleValue(), goal.target().doubleValue(), goal.unit());
        }
    }

    /**
     * One achievement and its badge.
     *
     * @param key the achievement, such as {@code first_rep}; a placeholder for a secret not yet earned
     * @param name the badge's name
     * @param description how to earn it
     * @param category the section of the page
     * @param tier the badge's frame
     * @param xp the XP it gives
     * @param premium only a verified lift (Premium) can earn it
     * @param secret hidden until earned
     * @param earned whether it has been earned
     * @param earnedAt when it was earned
     * @param verified reached with a verified lift; the badge shows the green check
     * @param goal how far along I am; only on my own page, for badges I have not earned
     */
    @Schema(name = "Achievement")
    public record AchievementResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String key,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String description,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) AchievementCategory category,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BadgeTier tier,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int xp,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean premium,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean secret,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean earned,
            Instant earnedAt,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean verified,
            GoalResponse goal) {

        static AchievementResponse from(AchievementView v) {
            return new AchievementResponse(v.key(), v.name(), v.description(), v.category(), v.tier(), v.xp(),
                    v.premium(), v.secret(), v.earned(), v.earnedAt(), v.verified(), GoalResponse.from(v.goal()));
        }
    }

    /**
     * My level and anything new to celebrate.
     *
     * @param level my level
     * @param unseen badges earned since the app last showed them, oldest first
     * @param levelUpFrom the level the app last celebrated, when I have gone up since; otherwise absent
     */
    @Schema(name = "MyProgress")
    public record ProgressResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LevelResponse level,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<AchievementResponse> unseen,
            Integer levelUpFrom) {

        static ProgressResponse from(MyProgress p) {
            return new ProgressResponse(LevelResponse.from(p.level()),
                    p.unseen().stream().map(AchievementResponse::from).toList(), p.levelUpFrom());
        }
    }

    /**
     * Someone's achievements page.
     *
     * @param level their level; always shown
     * @param visible whether I may see their badges
     * @param earnedCount how many they have earned
     * @param totalCount how many can be earned
     * @param showcase the badges under their name, in order
     * @param achievements earned badges, or every badge with progress on my own page
     */
    @Schema(name = "AchievementsPage")
    public record AchievementsResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LevelResponse level,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean visible,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int earnedCount,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int totalCount,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<AchievementResponse> showcase,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<AchievementResponse> achievements) {

        static AchievementsResponse from(AchievementsPage p) {
            return new AchievementsResponse(LevelResponse.from(p.level()), p.visible(), p.earnedCount(), p.totalCount(),
                    p.showcase().stream().map(AchievementResponse::from).toList(),
                    p.achievements().stream().map(AchievementResponse::from).toList());
        }
    }
}
