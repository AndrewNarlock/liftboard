package com.liftboard.support;

import com.liftboard.common.error.ApiErrorWriter;
import com.liftboard.config.LiftboardProperties;
import com.liftboard.config.SecurityConfig;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;

/**
 * Adds the real security rules and error writer to a {@code @WebMvcTest} slice, so controller
 * tests run behind the same filter chain as production. Import it in every web-layer test.
 */
@TestConfiguration(proxyBeanMethods = false)
@Import({SecurityConfig.class, ApiErrorWriter.class})
@EnableConfigurationProperties(LiftboardProperties.class)
public class WebLayerTestConfig {
}
