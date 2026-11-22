package com.liftboard.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Turns on scheduled jobs (clean-up and account purge) in the worker process only, so the API never
 * runs them and two processes never run the same job.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "liftboard.worker.enabled", havingValue = "true")
public class SchedulingConfig {
}
