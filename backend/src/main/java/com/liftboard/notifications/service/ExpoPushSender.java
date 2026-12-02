package com.liftboard.notifications.service;

import com.liftboard.notifications.domain.PushMessages.PushMessage;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sends pushes through Expo's push service (docs/adr/0017), which forwards them to Firebase Cloud
 * Messaging (Android) and Apple Push Notification service (iOS). It is free and needs no account
 * key on the server; the app registers its Expo push token with us.
 *
 * <p>Delivery is best effort: a failed send is logged and dropped, because the notification is still
 * in the in-app list. Tokens Expo reports as {@code DeviceNotRegistered} (the app was uninstalled)
 * are returned so they can be forgotten.
 */
public class ExpoPushSender implements PushSender {

    private static final Logger log = LoggerFactory.getLogger(ExpoPushSender.class);
    /** Expo accepts at most 100 messages per request. */
    static final int MAX_PER_REQUEST = 100;

    private final HttpClient http;
    private final JsonMapper json;
    private final URI endpoint;
    private final String accessToken;

    /**
     * Creates the sender.
     *
     * @param http the HTTP client
     * @param json writes and reads the request and response
     * @param endpoint Expo's send endpoint
     * @param accessToken an Expo access token, or empty if the project does not require one
     */
    public ExpoPushSender(HttpClient http, JsonMapper json, URI endpoint, String accessToken) {
        this.http = http;
        this.json = json;
        this.endpoint = endpoint;
        this.accessToken = accessToken == null ? "" : accessToken;
    }

    @Override
    public List<String> send(List<String> tokens, PushMessage message) {
        List<String> gone = new ArrayList<>();
        for (int start = 0; start < tokens.size(); start += MAX_PER_REQUEST) {
            List<String> chunk = tokens.subList(start, Math.min(tokens.size(), start + MAX_PER_REQUEST));
            gone.addAll(sendChunk(chunk, message));
        }
        return gone;
    }

    private List<String> sendChunk(List<String> tokens, PushMessage message) {
        List<Map<String, Object>> body = new ArrayList<>();
        for (String token : tokens) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("to", token);
            item.put("title", message.title());
            item.put("body", message.body());
            item.put("sound", "default");
            item.put("channelId", "default");
            item.put("data", Map.of("url", "/notifications"));
            body.add(item);
        }
        HttpRequest.Builder request = HttpRequest.newBuilder(endpoint)
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        if (!accessToken.isBlank()) {
            request.header("Authorization", "Bearer " + accessToken);
        }
        try {
            HttpResponse<String> response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                log.warn("Expo push service answered {} for {} device(s)", response.statusCode(), tokens.size());
                return List.of();
            }
            return unregistered(tokens, json.readTree(response.body()));
        } catch (IOException e) {
            log.warn("Could not reach the Expo push service: {}", e.getMessage());
            return List.of();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return List.of();
        }
    }

    /** Reads the tickets: one per message, in order. */
    static List<String> unregistered(List<String> tokens, JsonNode response) {
        List<String> gone = new ArrayList<>();
        JsonNode tickets = response.path("data");
        for (int i = 0; i < tokens.size() && i < tickets.size(); i++) {
            JsonNode ticket = tickets.get(i);
            if ("error".equals(ticket.path("status").asString(""))) {
                String error = ticket.path("details").path("error").asString("");
                if ("DeviceNotRegistered".equals(error)) {
                    gone.add(tokens.get(i));
                } else {
                    log.warn("Expo refused a push: {}", error.isEmpty() ? "unknown error" : error);
                }
            }
        }
        return gone;
    }
}
