package com.liftboard;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Entry point for the LiftBoard API and background worker.
 *
 * <p>Both run from this one application. The {@code liftboard.role} setting decides which one a
 * process is (see {@code docs/adr/0004-single-server-deployment.md}).
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class LiftboardApplication {

    /**
     * Starts the application.
     *
     * @param args command-line arguments, passed through to Spring Boot
     */
    public static void main(String[] args) {
        SpringApplication.run(LiftboardApplication.class, args);
    }
}
