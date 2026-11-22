package com.liftboard.config;

import java.util.concurrent.Executor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/** Background thread pools. */
@Configuration(proxyBeanMethods = false)
public class ExecutorConfig {

    /**
     * Sends email off the request thread. Small and bounded: if the mail server is down, at most a
     * few hundred messages wait, and the API itself is never blocked.
     *
     * @return the executor used by {@code Mailer}
     */
    @Bean(name = "mailExecutor", destroyMethod = "shutdown")
    public Executor mailExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix("mail-");
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(500);
        // Let queued messages finish when the application stops, for up to 10 seconds.
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(10);
        executor.initialize();
        return executor;
    }
}
