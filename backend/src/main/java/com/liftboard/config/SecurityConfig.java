package com.liftboard.config;

import com.liftboard.common.error.ApiError;
import com.liftboard.common.error.ApiErrorWriter;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.common.web.RequestId;
import jakarta.servlet.DispatcherType;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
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
 * <p>The rule is deny by default: a path is closed unless it is listed here as public. Everything
 * else needs a valid access token in the {@code Authorization: Bearer} header.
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
        // The signup form checks whether a username is free. Usernames are public anyway.
        "/api/v1/auth/username-availability",
    };

    /**
     * Sign-in endpoints anyone may call with POST. Each one is rate limited, and none of them reveal
     * whether an email address has an account. A refresh or logout call is authorized by the
     * refresh token in its body, not by an access token.
     */
    static final String[] PUBLIC_POST_PATHS = {
        "/api/v1/auth/signup",
        "/api/v1/auth/signup/verify",
        "/api/v1/auth/signup/resend",
        "/api/v1/auth/login",
        "/api/v1/auth/social",
        "/api/v1/auth/refresh",
        "/api/v1/auth/logout",
        "/api/v1/auth/password-reset",
        "/api/v1/auth/password-reset/confirm",
    };

    /**
     * Local-disk media (development only). Each request carries an HMAC signature that the
     * controller checks, so the signature is the credential. Never open in production, which uses
     * pre-signed R2 URLs instead.
     */
    static final String LOCAL_MEDIA_PATH = "/api/v1/media/local/**";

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
            ApiErrorWriter errors, @Value("${liftboard.media.storage:local}") String mediaStorage) throws Exception {
        boolean localMedia = "local".equalsIgnoreCase(mediaStorage);
        AuthenticationEntryPoint unauthenticated = authenticationEntryPoint(errors);
        AccessDeniedHandler denied = accessDeniedHandler(errors);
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
                .authorizeHttpRequests(authorize -> {
                    // Lets the container show our error page for a request that already failed.
                    authorize.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                            .requestMatchers(HttpMethod.GET, PUBLIC_GET_PATHS).permitAll()
                            .requestMatchers(HttpMethod.POST, PUBLIC_POST_PATHS).permitAll();
                    if (localMedia) {
                        authorize.requestMatchers(HttpMethod.GET, LOCAL_MEDIA_PATH).permitAll()
                                .requestMatchers(HttpMethod.PUT, LOCAL_MEDIA_PATH).permitAll();
                    }
                    authorize.anyRequest().authenticated();
                })
                // Every other call needs a valid access token (a JWT we signed), checked by the
                // JwtDecoder bean from the auth feature.
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .jwt(Customizer.withDefaults())
                        .authenticationEntryPoint(unauthenticated)
                        .accessDeniedHandler(denied))
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint(unauthenticated)
                        .accessDeniedHandler(denied));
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
