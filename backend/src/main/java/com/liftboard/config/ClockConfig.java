package com.liftboard.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Provides the application clock.
 *
 * <p>Code that needs the current time asks for this {@link Clock} instead of calling
 * {@code Instant.now()}, so tests can fix the time (for example, a lifter who turns 25 tomorrow).
 */
@Configuration(proxyBeanMethods = false)
public class ClockConfig {

    /**
     * Returns the clock used everywhere in the application.
     *
     * @return a UTC system clock; all stored times are UTC
     */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
