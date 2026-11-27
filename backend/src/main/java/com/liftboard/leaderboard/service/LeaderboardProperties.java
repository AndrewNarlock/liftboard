package com.liftboard.leaderboard.service;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Leaderboard settings, read from {@code liftboard.leaderboard.*}.
 *
 * @param verifiedBoardEnabled the feature flag for the Verified board (docs/PLAN.md Phase 3). Off
 *     until lift videos ship in Phase 7: the API refuses the Verified tier and the app shows only the
 *     Unverified board. Its data model and queries exist and are tested already
 * @param defaultPageSize rows per board page when the app does not ask for a number
 * @param maxPageSize the most rows one board page returns
 */
@ConfigurationProperties("liftboard.leaderboard")
@Validated
public record LeaderboardProperties(
        @DefaultValue("false") boolean verifiedBoardEnabled,
        @Min(1) @Max(100) @DefaultValue("50") int defaultPageSize,
        @Min(1) @Max(200) @DefaultValue("100") int maxPageSize) {
}
