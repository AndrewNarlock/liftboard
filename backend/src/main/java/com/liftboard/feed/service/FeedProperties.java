package com.liftboard.feed.service;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Feed settings, read from {@code liftboard.feed.*}.
 *
 * @param nearbyRadiusKm how far the Nearby tab looks (docs/PLAN.md section 5.5)
 * @param nearbyMaxGyms at most this many of the nearest gyms feed the Nearby tab, which caps the
 *     cost of a page in dense cities
 * @param pageSize posts per page when the app does not ask for a number (docs/PLAN.md section 5.5)
 * @param maxPageSize the most posts or comments one page returns
 * @param postsPerDay the most posts one account may make in a day
 * @param commentsPerHour the most comments one account may write in an hour
 * @param likesPerHour the most likes and unlikes one account may make in an hour
 */
@ConfigurationProperties("liftboard.feed")
@Validated
public record FeedProperties(
        @Min(1) @Max(100) @DefaultValue("25") int nearbyRadiusKm,
        @Min(1) @Max(5000) @DefaultValue("500") int nearbyMaxGyms,
        @Min(1) @Max(50) @DefaultValue("20") int pageSize,
        @Min(1) @Max(100) @DefaultValue("50") int maxPageSize,
        @Min(1) @Max(10_000) @DefaultValue("30") int postsPerDay,
        @Min(1) @Max(10_000) @DefaultValue("120") int commentsPerHour,
        @Min(1) @Max(100_000) @DefaultValue("600") int likesPerHour) {
}
