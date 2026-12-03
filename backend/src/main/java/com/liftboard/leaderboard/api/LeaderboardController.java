package com.liftboard.leaderboard.api;

import com.liftboard.common.error.ApiError;
import com.liftboard.common.web.AuthenticatedUser;
import com.liftboard.leaderboard.api.BoardResponses.BeatThisResponse;
import com.liftboard.leaderboard.api.BoardResponses.BoardResponse;
import com.liftboard.leaderboard.api.BoardResponses.GymRecordsResponse;
import com.liftboard.leaderboard.api.StatsResponses.BoardOptionsResponse;
import com.liftboard.leaderboard.api.StatsResponses.LifterStatsResponse;
import com.liftboard.leaderboard.domain.AgeGroup;
import com.liftboard.leaderboard.domain.BoardType;
import com.liftboard.leaderboard.domain.TimeRange;
import com.liftboard.leaderboard.service.LeaderboardService;
import com.liftboard.leaderboard.service.LeaderboardViews.BoardRequest;
import com.liftboard.leaderboard.service.LifterStatsService;
import com.liftboard.lifts.domain.VerificationStatus;
import com.liftboard.users.domain.Division;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Gym boards, the "Beat this" card, gym records, filter options and lifter stats.
 */
@RestController
@RequestMapping(value = "/api/v1", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Leaderboards", description = "Per-gym boards, records and lifter stats")
@SecurityRequirement(name = "bearer")
@Validated
public class LeaderboardController {

    private final LeaderboardService boards;
    private final LifterStatsService stats;

    /**
     * Creates the controller.
     *
     * @param boards boards, cards and records
     * @param stats lifter stats
     */
    public LeaderboardController(LeaderboardService boards, LifterStatsService stats) {
        this.boards = boards;
        this.stats = stats;
    }

    /**
     * Reads a page of a gym's board.
     *
     * @param caller the signed-in user
     * @param id the gym
     * @param board which board
     * @param tier Verified or Unverified
     * @param division only men or only women; open (or none) for everyone
     * @param ageGroup only this age group
     * @param weightClass only this weight class of the division
     * @param myBracket the caller's own bracket in place of the three filters above
     * @param range how far back
     * @param singlesOnly only one-rep sets
     * @param cursor where the previous page ended
     * @param limit rows per page
     * @return the page and the caller's own row
     */
    @GetMapping("/gyms/{id}/leaderboard")
    @Operation(operationId = "getLeaderboard", summary = "A gym's board",
            description = "Each lifter appears once, with their best lift matching every filter, ranked by the weight "
                    + "lifted (equal weights: more reps, then whoever lifted first). Age group and weight class are "
                    + "the lifter's when they lifted. The open division includes everyone. Lifters who hide body "
                    + "stats are left out of age-group and weight-class boards.")
    @ApiResponse(responseCode = "200", description = "One page, with the caller's own row.")
    @ApiResponse(responseCode = "400", description = "A filter, cursor or limit is not valid.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No such gym, or the Verified board is not available yet.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public BoardResponse board(AuthenticatedUser caller, @PathVariable UUID id,
            @RequestParam BoardType board,
            @RequestParam(defaultValue = "UNVERIFIED") VerificationStatus tier,
            @Parameter(description = "`MEN` or `WOMEN`; `OPEN` or left out for everyone")
            @RequestParam(required = false) Division division,
            @RequestParam(required = false) AgeGroup ageGroup,
            @Parameter(description = "A code from `GET /leaderboard/options` for the division (the open classes "
                    + "when no division is given), for example `83` or `120+`")
            @RequestParam(required = false) String weightClass,
            @Parameter(description = "Use the caller's own division, age group today and weight class at their "
                    + "latest body weight, in place of `division`, `ageGroup` and `weightClass`")
            @RequestParam(defaultValue = "false") boolean myBracket,
            @RequestParam(defaultValue = "ALL_TIME") TimeRange range,
            @RequestParam(defaultValue = "false") boolean singlesOnly,
            @Parameter(description = "From the previous page's `nextCursor`") @RequestParam(required = false)
            String cursor,
            @Parameter(description = "1 to 100; 50 when left out") @RequestParam(required = false) Integer limit) {
        return BoardResponse.from(boards.board(caller.id(), new BoardRequest(id, board, tier, division, ageGroup,
                weightClass, myBracket, range, singlesOnly, cursor, limit)));
    }

    /**
     * Works out where the caller stands on a board, with the same filters as the board, and what
     * they need to take first place.
     *
     * @param caller the signed-in user
     * @param id the gym
     * @param board which board
     * @param tier Verified or Unverified
     * @param division as for the board
     * @param ageGroup as for the board
     * @param weightClass as for the board
     * @param myBracket as for the board
     * @param range as for the board
     * @param singlesOnly as for the board
     * @return the card
     */
    @GetMapping("/gyms/{id}/leaderboard/beat-this")
    @Operation(operationId = "getBeatThis", summary = "The number to beat on a board",
            description = "Takes the same filters as `GET /gyms/{id}/leaderboard`, so the card always matches the "
                    + "board on screen.")
    @ApiResponse(responseCode = "200", description = "The card.")
    @ApiResponse(responseCode = "400", description = "A filter is not valid.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No such gym, or the Verified board is not available yet.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public BeatThisResponse beatThis(AuthenticatedUser caller, @PathVariable UUID id, @RequestParam BoardType board,
            @RequestParam(defaultValue = "UNVERIFIED") VerificationStatus tier,
            @RequestParam(required = false) Division division,
            @RequestParam(required = false) AgeGroup ageGroup,
            @RequestParam(required = false) String weightClass,
            @RequestParam(defaultValue = "false") boolean myBracket,
            @RequestParam(defaultValue = "ALL_TIME") TimeRange range,
            @RequestParam(defaultValue = "false") boolean singlesOnly) {
        return BeatThisResponse.from(boards.beatThis(caller.id(), new BoardRequest(id, board, tier, division,
                ageGroup, weightClass, myBracket, range, singlesOnly, null, null)));
    }

    /**
     * Returns who holds first place for each lift at a gym.
     *
     * @param caller the signed-in user
     * @param id the gym
     * @return the record holders
     */
    @GetMapping("/gyms/{id}/records")
    @Operation(operationId = "getGymRecords", summary = "A gym's record holders",
            description = "First place on each lift's all-time board. Shows the Verified record when there is one "
                    + "and that board is on; otherwise the Unverified record, labeled by `tier`.")
    @ApiResponse(responseCode = "200", description = "At most one record per lift.")
    @ApiResponse(responseCode = "404", description = "No such gym.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public GymRecordsResponse records(AuthenticatedUser caller, @PathVariable UUID id) {
        return GymRecordsResponse.from(boards.records(caller.id(), id));
    }

    /**
     * Returns the choices for board filters.
     *
     * @return the options
     */
    @GetMapping("/leaderboard/options")
    @Operation(operationId = "getBoardOptions", summary = "Board filter choices",
            description = "Age groups, each division's weight classes, and whether the Verified board is available.")
    public BoardOptionsResponse options() {
        return BoardOptionsResponse.from(boards.options());
    }

    /**
     * Returns a lifter's stats.
     *
     * @param caller the signed-in user
     * @param username whose stats
     * @return bests, progress and records held
     */
    @GetMapping("/users/{username}/lift-stats")
    @Operation(operationId = "getLifterStats", summary = "A lifter's stats",
            description = "Best of each lift on each board, a progress chart per lift, and gym records held. "
                    + "Private (followers-only) profiles show their stats only to their owner.")
    @ApiResponse(responseCode = "200", description = "The stats.")
    @ApiResponse(responseCode = "403", description = "The profile is private.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No such user.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public LifterStatsResponse stats(AuthenticatedUser caller,
            @PathVariable @Pattern(regexp = "^[A-Za-z0-9_]{3,20}$") String username) {
        return LifterStatsResponse.from(stats.stats(caller.id(), username));
    }
}
