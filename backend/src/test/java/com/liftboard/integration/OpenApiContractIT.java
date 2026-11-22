package com.liftboard.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Guards the API contract. The OpenAPI document produced by the running application must equal the
 * committed copy at {@code docs/api/openapi.json}, which the mobile client's types are generated
 * from. So an API change cannot merge without a visible, reviewed change to that file.
 *
 * <p>After changing the API on purpose, refresh the committed copy with
 * {@code ./gradlew integrationTest -PupdateOpenApi}, then run {@code npm run generate:api} in
 * {@code mobile/}.
 */
class OpenApiContractIT extends IntegrationTest {

    private static final Path SPEC = Path.of(System.getProperty("liftboard.openapi.spec"));
    private static final boolean UPDATE = Boolean.getBoolean("liftboard.openapi.update");

    @Autowired
    private JsonMapper json;

    @Test
    void runningApiMatchesTheCommittedContract() throws Exception {
        HttpResponse<String> response = get("/v3/api-docs");
        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode actual = json.readTree(response.body());

        if (UPDATE) {
            Files.createDirectories(SPEC.getParent());
            String pretty = json.writerWithDefaultPrettyPrinter().writeValueAsString(actual);
            Files.writeString(SPEC, pretty.replace("\r\n", "\n") + "\n", StandardCharsets.UTF_8);
            return;
        }

        assertThat(SPEC)
                .withFailMessage("%s is missing. Create it with: ./gradlew integrationTest -PupdateOpenApi", SPEC)
                .exists();
        JsonNode committed = json.readTree(Files.readString(SPEC, StandardCharsets.UTF_8));
        assertThat(actual)
                .withFailMessage("The API no longer matches docs/api/openapi.json. If the change is intended, run "
                        + "'./gradlew integrationTest -PupdateOpenApi' in backend/ and 'npm run generate:api' in "
                        + "mobile/, then commit both files.")
                .isEqualTo(committed);
    }

    @Test
    void contractDescribesTheHealthEndpointAndTheSharedErrorFormat() throws Exception {
        JsonNode spec = json.readTree(get("/v3/api-docs").body());

        assertThat(spec.at("/info/version").asString()).isEqualTo("v1");
        assertThat(spec.at("/paths/~1api~1v1~1health/get/operationId").asString()).isEqualTo("getHealth");
        assertThat(spec.at("/paths/~1api~1v1~1health/get/responses/503/content").has("application/problem+json"))
                .isTrue();
        assertThat(spec.at("/components/schemas/ApiError/required").toString())
                .contains("type", "title", "status", "detail", "code");
        // Only /api paths are part of the contract; operational endpoints are not advertised.
        spec.at("/paths").propertyNames().forEach(path -> assertThat(path).startsWith("/api/"));
    }

    @Test
    void identityAndDeviceFactsAreNeverRequestParameters() throws Exception {
        String spec = get("/v3/api-docs").body();

        // The caller comes from the access token and the client facts from the connection.
        assertThat(spec).doesNotContain("\"name\":\"caller\"", "\"name\":\"client\"", "AuthenticatedUser", "ClientInfo");
        assertThat(json.readTree(spec).at("/paths/~1api~1v1~1users~1me/get/security/0").has("bearer")).isTrue();
    }
}
