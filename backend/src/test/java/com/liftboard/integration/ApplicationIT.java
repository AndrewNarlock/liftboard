package com.liftboard.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.liftboard.system.repository.DatabaseProbe;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The whole application starts, migrates a real PostGIS database and answers over HTTP. */
class ApplicationIT extends IntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private DatabaseProbe databaseProbe;

    @Autowired
    private JsonMapper json;

    @Test
    void flywayAppliedTheFirstMigration() {
        List<String> applied = jdbc.queryForList(
                "SELECT version FROM flyway_schema_history WHERE success ORDER BY installed_rank", String.class);

        assertThat(applied).startsWith("1");
    }

    @Test
    void postgisAndTrigramExtensionsAreInstalled() {
        List<String> extensions = jdbc.queryForList("SELECT extname FROM pg_extension", String.class);

        assertThat(extensions).contains("postgis", "pg_trgm");
    }

    @Test
    void spatialDistanceQueriesWork() {
        // Two points about 111 m apart (0.001 degrees of latitude) in Seattle.
        String sql = """
                SELECT ST_DWithin(
                    ST_SetSRID(ST_MakePoint(-122.3321, 47.6062), 4326)::geography,
                    ST_SetSRID(ST_MakePoint(-122.3321, 47.6072), 4326)::geography,
                    ?)
                """;

        assertThat(jdbc.queryForObject(sql, Boolean.class, 300)).isTrue();
        assertThat(jdbc.queryForObject(sql, Boolean.class, 50)).isFalse();
    }

    @Test
    void trigramSimilarityWorks() {
        Double similarity = jdbc.queryForObject("SELECT similarity('golds gym', 'gold gym')", Double.class);

        assertThat(similarity).isGreaterThan(0.5);
    }

    @Test
    void databaseProbeReachesTheRealDatabase() {
        assertThat(databaseProbe.isReachable()).isTrue();
    }

    @Test
    void healthEndpointAnswersOverHttpWithoutAToken() throws Exception {
        Instant before = Instant.now().minus(Duration.ofSeconds(5));

        HttpResponse<String> response = get("/api/v1/health");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Content-Type")).hasValueSatisfying(
                type -> assertThat(type).startsWith("application/json"));
        assertThat(response.headers().firstValue("X-Request-Id")).isPresent();
        JsonNode body = json.readTree(response.body());
        assertThat(body.get("status").asString()).isEqualTo("UP");
        assertThat(body.get("version").asString()).isNotBlank();
        assertThat(Instant.parse(body.get("serverTime").asString())).isAfter(before);
    }

    @Test
    void actuatorHealthIsUpAndShowsNoDetails() throws Exception {
        HttpResponse<String> response = getManagement("/actuator/health");

        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode body = json.readTree(response.body());
        assertThat(body.get("status").asString()).isEqualTo("UP");
        assertThat(body.has("components")).isFalse();
        assertThat(body.has("details")).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/actuator/health/liveness", "/actuator/health/readiness"})
    void probesUsedByDockerAndTheDeployScriptAreUp(String path) throws Exception {
        HttpResponse<String> response = getManagement(path);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(json.readTree(response.body()).get("status").asString()).isEqualTo("UP");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness"})
    void healthChecksAreNotServedOnThePublicPort(String path) throws Exception {
        HttpResponse<String> response = get(path);

        assertThat(response.statusCode()).isEqualTo(404);
        assertProblem(response, "NOT_FOUND");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/actuator", "/actuator/env", "/actuator/beans", "/actuator/heapdump", "/actuator/metrics"})
    void theManagementPortServesNothingButHealth(String path) throws Exception {
        HttpResponse<String> response = getManagement(path);

        assertThat(response.statusCode()).isIn(401, 404);
        assertThat(response.body()).doesNotContain("\"_links\"", "propertySources", "\"beans\"");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "/actuator", "/actuator/env", "/actuator/beans", "/actuator/heapdump", "/actuator/metrics",
        "/api/v1/users/me", "/swagger-ui.html", "/",
    })
    void nothingElseIsReachableWithoutAToken(String path) throws Exception {
        HttpResponse<String> response = get(path);

        assertThat(response.statusCode()).isEqualTo(401);
        assertProblem(response, "UNAUTHENTICATED");
    }

    @Test
    void aRequestRejectedBeforeItReachesAControllerStillUsesTheErrorFormat() throws Exception {
        // Spring Security's firewall refuses a semicolon in the path and the servlet container
        // forwards to the error page, so this exercises ApiErrorController end to end.
        HttpResponse<String> response = get("/api/v1/health;jsessionid=abc");

        assertThat(response.statusCode()).isEqualTo(400);
        assertProblem(response, "MALFORMED_REQUEST");
    }

    @Test
    void errorResponsesNeverContainAStackTraceOrServerDetails() throws Exception {
        HttpResponse<String> response = send(HttpRequest.newBuilder(uri("/api/v1/health;x=1")).GET());

        assertThat(response.body()).doesNotContain("Exception", "org.springframework", "at com.liftboard", "Tomcat");
        assertThat(response.headers().firstValue("Server")).isEmpty();
    }

    private void assertProblem(HttpResponse<String> response, String code) {
        assertThat(response.headers().firstValue("Content-Type")).hasValueSatisfying(
                type -> assertThat(type).startsWith("application/problem+json"));
        JsonNode body = json.readTree(response.body());
        assertThat(body.get("code").asString()).isEqualTo(code);
        assertThat(body.get("status").asInt()).isEqualTo(response.statusCode());
        assertThat(body.get("requestId").asString())
                .isEqualTo(response.headers().firstValue("X-Request-Id").orElseThrow());
    }
}
