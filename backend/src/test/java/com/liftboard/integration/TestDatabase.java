package com.liftboard.integration;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * The real PostgreSQL with PostGIS that integration tests run against. Never a mock, never H2.
 *
 * <p>By default one throwaway container is started through Testcontainers (needs Docker) and
 * shared by the whole test run. On a machine without Docker, point the tests at an existing
 * disposable PostGIS database with these environment variables instead:
 *
 * <pre>
 * LIFTBOARD_TEST_DB_URL       jdbc:postgresql://localhost:5432/liftboard_test
 * LIFTBOARD_TEST_DB_USER      a role allowed to create extensions
 * LIFTBOARD_TEST_DB_PASSWORD  its password
 * </pre>
 */
final class TestDatabase {

    /** Must match the image in infra/docker-compose.*.yml so tests and production agree. */
    static final String IMAGE = "postgis/postgis:16-3.5";

    private static final String EXTERNAL_URL = System.getenv("LIFTBOARD_TEST_DB_URL");

    private static PostgreSQLContainer container;

    private TestDatabase() {
    }

    /** Points Spring's data source at the test database, starting the container on first use. */
    static synchronized void register(DynamicPropertyRegistry registry) {
        if (EXTERNAL_URL != null && !EXTERNAL_URL.isBlank()) {
            registry.add("spring.datasource.url", () -> EXTERNAL_URL);
            registry.add("spring.datasource.username", () -> System.getenv("LIFTBOARD_TEST_DB_USER"));
            registry.add("spring.datasource.password", () -> System.getenv("LIFTBOARD_TEST_DB_PASSWORD"));
            return;
        }
        if (container == null) {
            container = new PostgreSQLContainer(DockerImageName.parse(IMAGE).asCompatibleSubstituteFor("postgres"));
            // Not stopped here: Testcontainers removes it when the test JVM exits.
            container.start();
        }
        registry.add("spring.datasource.url", container::getJdbcUrl);
        registry.add("spring.datasource.username", container::getUsername);
        registry.add("spring.datasource.password", container::getPassword);
    }
}
