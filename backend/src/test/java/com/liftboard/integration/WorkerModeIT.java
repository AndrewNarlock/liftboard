package com.liftboard.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.liftboard.system.repository.DatabaseProbe;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.context.WebApplicationContext;

/**
 * The background worker is the same application started with the {@code worker} profile. It must
 * come up with database access but without a web server and without running migrations.
 */
@Tag("integration")
@SpringBootTest
@ActiveProfiles({"test", "worker"})
class WorkerModeIT {

    @Autowired
    private ApplicationContext context;

    @Autowired
    private DatabaseProbe databaseProbe;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        TestDatabase.register(registry);
    }

    @Test
    void startsWithoutAWebServer() {
        assertThat(context).isNotInstanceOf(WebApplicationContext.class);
        assertThat(context.getBeansOfType(SecurityFilterChain.class)).isEmpty();
    }

    @Test
    void doesNotRunMigrations() {
        assertThat(context.getBeansOfType(Flyway.class)).isEmpty();
    }

    @Test
    void canReachTheDatabase() {
        assertThat(databaseProbe.isReachable()).isTrue();
    }
}
