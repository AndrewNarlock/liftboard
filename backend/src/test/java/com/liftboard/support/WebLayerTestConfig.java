package com.liftboard.support;

import com.liftboard.common.error.ApiErrorWriter;
import com.liftboard.config.LiftboardProperties;
import com.liftboard.config.SecurityConfig;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtDecoder;

/**
 * Adds the real security rules and error writer to a {@code @WebMvcTest} slice, so controller
 * tests run behind the same filter chain as production. Import it in every web-layer test.
 *
 * <p>The token decoder here rejects every bearer token. To act as a signed-in user, use
 * {@code .with(TestUsers.as(userId))}, which puts an already-verified token in place.
 */
@TestConfiguration(proxyBeanMethods = false)
@Import({SecurityConfig.class, ApiErrorWriter.class})
@EnableConfigurationProperties(LiftboardProperties.class)
public class WebLayerTestConfig {

    /**
     * A decoder that refuses every token, so a test can never pass by accident with a fake one.
     *
     * @return the decoder
     */
    @Bean
    public JwtDecoder rejectingJwtDecoder() {
        return token -> {
            throw new BadJwtException("Web-layer tests do not accept real tokens");
        };
    }
}
