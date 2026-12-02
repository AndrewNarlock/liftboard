package com.liftboard.notifications.service;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Notification settings, read from {@code liftboard.notifications.*} (docs/adr/0017).
 *
 * @param pageSize notifications per inbox page when the app does not ask for a number
 * @param retention how long notifications are kept
 * @param maxTokensPerUser the most devices one account keeps registered for pushes
 * @param push how and how often pushes go out
 */
@ConfigurationProperties("liftboard.notifications")
@Validated
public record NotificationProperties(
        @Min(1) @Max(50) @DefaultValue("30") int pageSize,
        @NotNull @DefaultValue("90d") Duration retention,
        @Min(1) @Max(20) @DefaultValue("5") int maxTokensPerUser,
        @Valid @NotNull @DefaultValue Push push) {

    /**
     * Push settings.
     *
     * @param sender {@code log} writes pushes to the log (development, tests); {@code expo} sends them
     *     through Expo's free push service
     * @param expoUrl Expo's send endpoint
     * @param expoAccessToken an optional Expo access token, if "enhanced push security" is turned on
     *     for the Expo project; empty otherwise
     * @param dailyLimit the most pushes one person gets in 24 hours; the rest stay in the in-app list
     * @param delay how long a new notification waits before it can be pushed, so quick follow-ups
     *     (several likes in a minute) group into one push
     * @param minGap the least time between two pushes to one person; what arrives in between waits
     *     and goes out together
     * @param batchSize the most people one run of the push job handles
     */
    public record Push(
            @NotNull @DefaultValue("log") String sender,
            @NotNull @DefaultValue("https://exp.host/--/api/v2/push/send") String expoUrl,
            @NotNull @DefaultValue("") String expoAccessToken,
            @Min(1) @Max(100) @DefaultValue("5") int dailyLimit,
            @NotNull @DefaultValue("1m") Duration delay,
            @NotNull @DefaultValue("15m") Duration minGap,
            @Min(1) @Max(10_000) @DefaultValue("500") int batchSize) {

        /** Never prints the access token. */
        @Override
        public String toString() {
            return "Push[sender=" + sender + ", dailyLimit=" + dailyLimit + "]";
        }
    }
}
