package com.liftboard.integration;

import com.liftboard.integration.TestBeans.RecordingEmailSender;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Base class for tests that start the whole application on a random port against a real PostgreSQL
 * with PostGIS, and call it over real HTTP.
 *
 * <p>These tests carry the {@code integration} tag: {@code ./gradlew test} skips them and
 * {@code ./gradlew integrationTest} (or {@code check}) runs them. All of them share one
 * application context, so keep test data unique (random emails, usernames and client IPs) instead
 * of cleaning tables.
 */
@Tag("integration")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(TestBeans.class)
public abstract class IntegrationTest {

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    /** A valid password used by fixtures. */
    protected static final String PASSWORD = "correct horse battery";

    @Value("${local.server.port}")
    private int port;

    @Value("${local.management.port}")
    private int managementPort;

    @Autowired
    protected JsonMapper json;

    @Autowired
    protected RecordingEmailSender emails;

    /**
     * A client IP for this test instance. The API trusts X-Forwarded-For from localhost (it sits
     * behind a proxy in production), so each test can look like a different client and per-IP rate
     * limits do not leak between tests.
     */
    protected final String clientIp = randomIp();

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        TestDatabase.register(registry);
    }

    /** Sends a GET to the running application and returns the raw response. */
    protected HttpResponse<String> get(String path) throws IOException, InterruptedException {
        return send(HttpRequest.newBuilder(uri(path)).GET());
    }

    /** Sends any request to the running application and returns the raw response. */
    protected HttpResponse<String> send(HttpRequest.Builder request) throws IOException, InterruptedException {
        return HTTP.send(request.timeout(Duration.ofSeconds(10)).build(), HttpResponse.BodyHandlers.ofString());
    }

    /** Builds an absolute URL for a path on the running application's public port. */
    protected URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    /** Sends a GET to the internal management port, where the health checks live. */
    protected HttpResponse<String> getManagement(String path) throws IOException, InterruptedException {
        return send(HttpRequest.newBuilder(URI.create("http://localhost:" + managementPort + path)).GET());
    }

    /**
     * Sends a JSON request as this test's client.
     *
     * @param method the HTTP method
     * @param path the path
     * @param body an object to serialize as JSON, or {@code null} for no body
     * @param accessToken a bearer token, or {@code null}
     * @return the response
     */
    protected HttpResponse<String> call(String method, String path, Object body, String accessToken)
            throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(uri(path))
                .header("X-Forwarded-For", clientIp)
                .header("Accept", "application/json, application/problem+json");
        if (accessToken != null) {
            request.header("Authorization", "Bearer " + accessToken);
        }
        if (body == null) {
            request.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            request.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        }
        return send(request);
    }

    /** Parses a response body. */
    protected JsonNode body(HttpResponse<String> response) {
        return json.readTree(response.body());
    }

    /** A unique, valid email address. */
    protected static String newEmail() {
        return "user-" + UUID.randomUUID() + "@example.com";
    }

    /** A unique, valid username. */
    protected static String newUsername() {
        return "u_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }

    /** A signup form with valid values. */
    protected static Map<String, Object> signupForm(String email, String username) {
        Map<String, Object> form = new LinkedHashMap<>();
        form.put("email", email);
        form.put("password", PASSWORD);
        form.put("username", username);
        form.put("birthDate", LocalDate.now().minusYears(30).toString());
        form.put("division", "OPEN");
        form.put("confirmAdult", true);
        return form;
    }

    /**
     * Creates an account through the real signup flow and signs in.
     *
     * @return the new user
     */
    protected TestAccount signUp() throws IOException, InterruptedException {
        String email = newEmail();
        String username = newUsername();
        HttpResponse<String> started = call("POST", "/api/v1/auth/signup", signupForm(email, username), null);
        if (started.statusCode() != 202) {
            throw new AssertionError("signup failed: " + started.statusCode() + " " + started.body());
        }
        String code = RecordingEmailSender.codeIn(emails.await(email, "Your LiftBoard code"));
        HttpResponse<String> verified = call("POST", "/api/v1/auth/signup/verify",
                Map.of("email", email, "code", code), null);
        if (verified.statusCode() != 201) {
            throw new AssertionError("verify failed: " + verified.statusCode() + " " + verified.body());
        }
        JsonNode session = body(verified);
        return new TestAccount(UUID.fromString(session.get("userId").asString()), email, username,
                session.get("accessToken").asString(), session.get("refreshToken").asString());
    }

    private static String randomIp() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        return "10." + random.nextInt(256) + "." + random.nextInt(256) + "." + (1 + random.nextInt(254));
    }

    /**
     * A signed-up test user.
     *
     * @param id the user id
     * @param email the email
     * @param username the username
     * @param accessToken a valid access token
     * @param refreshToken a valid refresh token
     */
    protected record TestAccount(UUID id, String email, String username, String accessToken, String refreshToken) {
    }
}
