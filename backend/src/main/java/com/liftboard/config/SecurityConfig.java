package com.liftboard.config;

import com.liftboard.common.error.ApiError;
import com.liftboard.common.error.ApiErrorWriter;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.common.web.RequestId;
import jakarta.servlet.DispatcherType;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.header.writers.CrossOriginEmbedderPolicyHeaderWriter.CrossOriginEmbedderPolicy;
import org.springframework.security.web.header.writers.CrossOriginOpenerPolicyHeaderWriter.CrossOriginOpenerPolicy;
import org.springframework.security.web.header.writers.CrossOriginResourcePolicyHeaderWriter.CrossOriginResourcePolicy;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * The HTTP security rules for the whole API.
 *
 * <p>The rule is deny by default: a path is closed unless it is listed here as public. Phase 1 adds
 * token authentication; until then only the public paths below can be called at all.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class SecurityConfig {

    /** Paths anyone may call with GET, without credentials. Keep this list short. */
    static final String[] PUBLIC_GET_PATHS = {
        "/api/v1/health",
        // Liveness and readiness for Docker and the deploy script. These are served only on the
        // internal management port (8081), which is never published or proxied, and show no details.
        "/actuator/health",
        "/actuator/health/**",
        // The API description. Only served when springdoc is switched on (local and test).
        "/v3/api-docs",
        "/v3/api-docs/**",
    };

    /**
     * Builds the security filter chain.
     *
     * @param http Spring Security's builder
     * @param corsConfigurationSource the allowed browser origins
     * @param errors writes error responses in the shared format
     * @return the filter chain applied to every request
     * @throws Exception if the configuration is invalid
     */
    @Bean
    public SecurityFilterChain apiSecurity(HttpSecurity http, CorsConfigurationSource corsConfigurationSource,
            ApiErrorWriter errors) throws Exception {
        http
                // CSRF attacks rely on the browser attaching a cookie automatically. This API has no
                // cookies or sessions: every call must carry a bearer token in a header, which a
                // browser never adds by itself. So CSRF tokens would protect nothing here.
                .csrf(AbstractHttpConfigurer::disable)
                .cors(cors -> cors.configurationSource(corsConfigurationSource))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .headers(headers -> headers
                        // Only sent over HTTPS. One year, as browsers and scanners expect.
                        .httpStrictTransportSecurity(hsts -> hsts
                                .includeSubDomains(true)
                                .maxAgeInSeconds(Duration.ofDays(365).toSeconds()))
                        .frameOptions(frame -> frame.deny())
                        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.NO_REFERRER))
                        // The API returns JSON only, so a browser should never load anything from it.
                        .contentSecurityPolicy(csp -> csp.policyDirectives("default-src 'none'; frame-ancestors 'none'"))
                        .permissionsPolicyHeader(permissions -> permissions
                                .policy("camera=(), geolocation=(), microphone=()"))
                        // Keep other websites from reading or embedding API responses, which
                        // also shuts out Spectre-style side channels in browsers.
                        .crossOriginResourcePolicy(corp -> corp.policy(CrossOriginResourcePolicy.SAME_ORIGIN))
                        .crossOriginOpenerPolicy(coop -> coop.policy(CrossOriginOpenerPolicy.SAME_ORIGIN))
                        .crossOriginEmbedderPolicy(coep -> coep.policy(CrossOriginEmbedderPolicy.REQUIRE_CORP)))
                .authorizeHttpRequests(authorize -> authorize
                        // Lets the container show our error page for a request that already failed.
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, PUBLIC_GET_PATHS).permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint(authenticationEntryPoint(errors))
                        .accessDeniedHandler(accessDeniedHandler(errors)));
        return http.build();
    }

    /**
     * Builds the CORS rules from configuration.
     *
     * @param properties the application settings
     * @return rules that allow only the configured origins; with none configured, every
     *     cross-origin browser request is refused
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource(LiftboardProperties properties) {
        CorsConfiguration cors = new CorsConfiguration();
        cors.setAllowedOrigins(properties.cors().allowedOrigins());
        cors.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE"));
        cors.setAllowedHeaders(List.of(HttpHeaders.AUTHORIZATION, HttpHeaders.CONTENT_TYPE, RequestId.HEADER));
        cors.setExposedHeaders(List.of(RequestId.HEADER));
        cors.setAllowCredentials(false);
        cors.setMaxAge(Duration.ofHours(1));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", cors);
        return source;
    }

    /** Answers a request that has no valid credentials with a 401 in the shared error format. */
    private static AuthenticationEntryPoint authenticationEntryPoint(ApiErrorWriter errors) {
        return (request, response, exception) -> errors.write(response, ApiError.of(ErrorCode.UNAUTHENTICATED));
    }

    /** Answers a caller who is signed in but not allowed with a 403 in the shared error format. */
    private static AccessDeniedHandler accessDeniedHandler(ApiErrorWriter errors) {
        return (request, response, exception) -> errors.write(response, ApiError.of(ErrorCode.FORBIDDEN));
    }
}
