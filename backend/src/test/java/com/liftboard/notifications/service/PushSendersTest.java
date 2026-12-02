package com.liftboard.notifications.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.liftboard.notifications.domain.PushMessages.PushMessage;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The push senders: Expo's request and response handling (against a local stand-in), and logging. */
class PushSendersTest {

    private final JsonMapper json = JsonMapper.builder().build();
    private HttpServer server;

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    private URI serve(int status, String body, AtomicReference<String> request, AtomicReference<String> auth)
            throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/push", exchange -> {
            request.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            auth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        server.start();
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/push");
    }

    private ExpoPushSender expo(URI endpoint, String token) {
        return new ExpoPushSender(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build(), json, endpoint,
                token);
    }

    @Test
    void sendsOneMessagePerDeviceAndReturnsUninstalledDevices() throws IOException {
        AtomicReference<String> request = new AtomicReference<>();
        AtomicReference<String> auth = new AtomicReference<>();
        URI endpoint = serve(200, """
                {"data":[{"status":"ok","id":"a"},
                         {"status":"error","message":"gone","details":{"error":"DeviceNotRegistered"}},
                         {"status":"error","message":"slow down","details":{"error":"MessageRateExceeded"}}]}
                """, request, auth);
        List<String> gone = expo(endpoint, "expo-token").send(List.of("T1", "T2", "T3"),
                new PushMessage("LiftBoard", "Sam liked your post", 1));
        assertThat(gone).containsExactly("T2");
        JsonNode sent = json.readTree(request.get());
        assertThat(sent.size()).isEqualTo(3);
        assertThat(sent.get(0).get("to").asString()).isEqualTo("T1");
        assertThat(sent.get(0).get("body").asString()).isEqualTo("Sam liked your post");
        assertThat(sent.get(0).get("data").get("url").asString()).isEqualTo("/notifications");
        assertThat(auth.get()).isEqualTo("Bearer expo-token");
    }

    @Test
    void sendsNoAuthorizationWithoutAnAccessToken() throws IOException {
        AtomicReference<String> request = new AtomicReference<>();
        AtomicReference<String> auth = new AtomicReference<>();
        URI endpoint = serve(200, "{\"data\":[{\"status\":\"ok\"}]}", request, auth);
        assertThat(expo(endpoint, "").send(List.of("T1"), new PushMessage("t", "b", 1))).isEmpty();
        assertThat(auth.get()).isNull();
    }

    @Test
    void aFailingServiceIsLoggedNotThrown() throws IOException {
        URI endpoint = serve(500, "oops", new AtomicReference<>(), new AtomicReference<>());
        assertThat(expo(endpoint, null).send(List.of("T1"), new PushMessage("t", "b", 1))).isEmpty();
        // Nothing listens here, so the connection fails.
        URI nowhere = URI.create("http://127.0.0.1:1/push");
        assertThat(expo(nowhere, null).send(List.of("T1"), new PushMessage("t", "b", 1))).isEmpty();
    }

    @Test
    void splitsLargeBatchesIntoRequestsOfAHundred() throws IOException {
        List<Integer> sizes = new ArrayList<>();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/push", exchange -> {
            JsonNode body = json.readTree(exchange.getRequestBody().readAllBytes());
            sizes.add(body.size());
            byte[] bytes = "{\"data\":[]}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        server.start();
        List<String> tokens = new ArrayList<>();
        for (int i = 0; i < 250; i++) {
            tokens.add("T" + i);
        }
        expo(URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/push"), "")
                .send(tokens, new PushMessage("t", "b", 1));
        assertThat(sizes).containsExactly(ExpoPushSender.MAX_PER_REQUEST, ExpoPushSender.MAX_PER_REQUEST, 50);
    }

    @Test
    void readsTicketsDefensively() {
        assertThat(ExpoPushSender.unregistered(List.of("T1"), json.readTree("{}"))).isEmpty();
        assertThat(ExpoPushSender.unregistered(List.of("T1"), json.readTree("{\"data\":[{\"status\":\"error\"}]}")))
                .isEmpty();
    }

    @Test
    void theLoggingSenderKeepsWhatItWouldHaveSent() {
        LoggingPushSender sender = new LoggingPushSender();
        PushMessage message = new PushMessage("t", "b", 2);
        assertThat(sender.send(List.of("A", "B"), message)).isEmpty();
        assertThat(sender.sentTo("A")).containsExactly(message);
        assertThat(sender.sentTo("C")).isEmpty();
    }

    @Test
    void theConfigPicksTheSender() {
        PushConfig config = new PushConfig();
        assertThat(config.pushSender(properties("log"), json)).isInstanceOf(LoggingPushSender.class);
        assertThat(config.pushSender(properties(" EXPO "), json)).isInstanceOf(ExpoPushSender.class);
        assertThatThrownBy(() -> config.pushSender(properties("carrier-pigeon"), json))
                .isInstanceOf(IllegalStateException.class);
    }

    private static NotificationProperties properties(String sender) {
        return new NotificationProperties(30, Duration.ofDays(90), 5, new NotificationProperties.Push(sender,
                "https://exp.host/--/api/v2/push/send", "", 5, Duration.ofMinutes(1), Duration.ofMinutes(15), 500));
    }
}
