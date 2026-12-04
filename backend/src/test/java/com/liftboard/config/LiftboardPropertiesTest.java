package com.liftboard.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.annotation.Configuration;

/** Bad settings must stop the application at startup, not surface later as a security hole. */
class LiftboardPropertiesTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
            .withUserConfiguration(Config.class);

    @Test
    void noBrowserOriginIsAllowedByDefault() {
        runner.run(context -> assertThat(context.getBean(LiftboardProperties.class).cors().allowedOrigins()).isEmpty());
    }

    @Test
    void anEmptySettingMeansNoOrigins() {
        runner.withPropertyValues("liftboard.cors.allowed-origins=")
                .run(context -> assertThat(context.getBean(LiftboardProperties.class).cors().allowedOrigins()).isEmpty());
    }

    @Test
    void readsACommaSeparatedListOfExactOrigins() {
        runner.withPropertyValues("liftboard.cors.allowed-origins=https://admin.example.com,http://localhost:5173")
                .run(context -> assertThat(context.getBean(LiftboardProperties.class).cors().allowedOrigins())
                        .containsExactly("https://admin.example.com", "http://localhost:5173"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "*",
        "https://*.example.com",
        "admin.example.com",
        "https://admin.example.com/",
        "https://admin.example.com/path",
        "javascript://alert",
    })
    void refusesToStartWithAWildcardOrMalformedOrigin(String origin) {
        runner.withPropertyValues("liftboard.cors.allowed-origins=" + origin)
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void theSupportAddressDefaultsToAPlaceholderAndMustBeAnEmail() {
        runner.run(context -> assertThat(context.getBean(LiftboardProperties.class).email().support())
                .isEqualTo("support@liftboard.invalid"));
        runner.withPropertyValues("liftboard.email.support=not an address")
                .run(context -> assertThat(context).hasFailed());
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(LiftboardProperties.class)
    static class Config {
    }
}
