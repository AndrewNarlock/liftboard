package com.liftboard.users.service;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Abuse limits for following (docs/PLAN.md section 14.6), read from {@code liftboard.social.*}.
 *
 * @param followsPerDay the most follows and requests one account may make in a day
 * @param requestsPerDay of those, the most requests to followers-only profiles
 * @param declineCooldown how long a declined request cannot be sent again
 */
@ConfigurationProperties("liftboard.social")
@Validated
public record SocialProperties(
        @Min(1) @Max(10_000) @DefaultValue("200") int followsPerDay,
        @Min(1) @Max(10_000) @DefaultValue("50") int requestsPerDay,
        @DefaultValue("P30D") Duration declineCooldown) {
}
