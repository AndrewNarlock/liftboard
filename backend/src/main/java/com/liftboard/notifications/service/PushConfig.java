package com.liftboard.notifications.service;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Locale;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/**
 * Picks the push sender from {@code liftboard.notifications.push.sender}: {@code expo} sends real
 * pushes, {@code log} only logs them.
 */
@Configuration(proxyBeanMethods = false)
public class PushConfig {

    /**
     * Creates the push sender.
     *
     * @param properties the push settings
     * @param json for Expo's JSON
     * @return the sender
     * @throws IllegalStateException for an unknown sender name
     */
    @Bean
    public PushSender pushSender(NotificationProperties properties, JsonMapper json) {
        String sender = properties.push().sender().strip().toLowerCase(Locale.ROOT);
        return switch (sender) {
            case "log" -> new LoggingPushSender();
            case "expo" -> new ExpoPushSender(
                    HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build(), json,
                    URI.create(properties.push().expoUrl()), properties.push().expoAccessToken());
            default -> throw new IllegalStateException(
                    "liftboard.notifications.push.sender must be 'log' or 'expo', not '" + sender + "'");
        };
    }
}
