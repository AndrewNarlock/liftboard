package com.liftboard.config;

import com.liftboard.common.error.ApiError;
import com.liftboard.common.error.ApiErrorWriter;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.common.web.RequestId;
import com.liftboard.common.web.StaffTokens;
import jakarta.servlet.DispatcherType;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthenticatedAuthorizationManager;
import org.springframework.security.authorization.AuthorityAuthorizationManager;
import org.springframework.security.authorization.AuthorizationManagers;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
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
        // Staff sign-in for the admin page: password plus TOTP code, with its own stricter limit.
        "/api/v1/admin/auth/sign-in",
    };

    /**
     * Local-disk media (development only). Each request carries an HMAC signature that the
     * controller checks, so the signature is the credential. Never open in production, which uses
     * pre-signed R2 URLs instead.
     */
    static final String LOCAL_MEDIA_PATH = "/api/v1/media/local/**";

    /** The admin page's API. Staff tokens with at least the moderator role only. */
    static final String[] STAFF_PATHS = {"/api/v1/admin", "/api/v1/admin/**"};

    /** Admin endpoints that need the admin role. */
    static final String[] ADMIN_ONLY_PATHS = {"/api/v1/admin/audit-log", "/api/v1/admin/audit-log/**"};

    /** The admin web page's files (docs/adr/0016). Public; the API behind them is not. */
    static final String[] ADMIN_PAGE_PATHS = {"/admin", "/admin/", "/admin/**"};

    /**
     * The admin page may run only its own scripts and styles and talk only to this server. Images
     * may also come from the media storage's signed HTTPS URLs.
     */
    static final String ADMIN_PAGE_CSP = "default-src 'none'; script-src 'self'; style-src 'self'; "
            + "img-src 'self' data: https:; connect-src 'self'; base-uri 'none'; form-action 'none'; "
            + "frame-ancestors 'none'";

    /**
     * Serves the admin web page's static files with headers suited to a page rather than an API. It
     * runs before the API chain and covers only {@link #ADMIN_PAGE_PATHS}: GET and HEAD only, no
     * credentials, and a content security policy that allows nothing but the page's own files.
     *
     * @param http Spring Security's builder
     * @param errors writes error responses in the shared format
     * @param mediaStorage {@code local} in development, where media is served over plain HTTP
     * @return the filter chain for the admin page
     * @throws Exception if the configuration is invalid
     */
    @Bean
    @Order(1)
    public SecurityFilterChain adminPageSecurity(HttpSecurity http, ApiErrorWriter errors,
            @Value("${liftboard.media.storage:local}") String mediaStorage) throws Exception {
        // Local development serves media from this machine over plain HTTP.
        String csp = "local".equalsIgnoreCase(mediaStorage) ? ADMIN_PAGE_CSP.replace("https:", "https: http:")
                : ADMIN_PAGE_CSP;
        http
                .securityMatcher(ADMIN_PAGE_PATHS)
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .anonymous(Customizer.withDefaults())
                .headers(headers -> headers
                        .httpStrictTransportSecurity(hsts -> hsts
                                .includeSubDomains(true)
                                .maxAgeInSeconds(Duration.ofDays(365).toSeconds()))
                        .frameOptions(frame -> frame.deny())
                        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.NO_REFERRER))
                        .contentSecurityPolicy(policy -> policy.policyDirectives(csp))
                        .permissionsPolicyHeader(permissions -> permissions
                                .policy("camera=(), geolocation=(), microphone=()"))
                        .crossOriginResourcePolicy(corp -> corp.policy(CrossOriginResourcePolicy.SAME_ORIGIN))
                        .crossOriginOpenerPolicy(coop -> coop.policy(CrossOriginOpenerPolicy.SAME_ORIGIN)))
                .authorizeHttpRequests(authorize -> authorize
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, ADMIN_PAGE_PATHS).permitAll()
                        .requestMatchers(HttpMethod.HEAD, ADMIN_PAGE_PATHS).permitAll()
                        .anyRequest().denyAll())
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint(authenticationEntryPoint(errors))
                        .accessDeniedHandler(accessDeniedHandler(errors)));
        return http.build();
    }

    /**
     * Turns a verified access token into authorities. App tokens get none. A staff token (scope
     * {@code admin}) gets {@code SCOPE_admin} and {@code ROLE_MODERATOR}, plus {@code ROLE_ADMIN}
     * for an admin. {@code AccessGate} has already checked the role against the database.
     *
     * @return the converter
     */
    static JwtAuthenticationConverter staffAwareAuthorities() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(staffAuthorities());
        return converter;
    }

    /**
     * The authorities part of {@link #staffAwareAuthorities()}, on its own so tests can apply it.
     *
     * @return the converter from a token to its authorities
     */
    static Converter<Jwt, Collection<GrantedAuthority>> staffAuthorities() {
        JwtGrantedAuthoritiesConverter scopes = new JwtGrantedAuthoritiesConverter();
        return jwt -> {
            List<GrantedAuthority> authorities = new ArrayList<>(scopes.convert(jwt));
            if (StaffTokens.isStaffToken(jwt)) {
                authorities.add(new SimpleGrantedAuthority(StaffTokens.MODERATOR_AUTHORITY));
                if ("ADMIN".equals(jwt.getClaimAsString(StaffTokens.ROLE_CLAIM))) {
                    authorities.add(new SimpleGrantedAuthority(StaffTokens.ADMIN_AUTHORITY));
                }
            }
            return authorities;
        };
    }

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
                    // The admin page's API takes staff tokens only (docs/adr/0016). Reading the
                    // audit log needs the admin role; everything else there needs moderator.
                    authorize.requestMatchers(ADMIN_ONLY_PATHS).hasAuthority(StaffTokens.ADMIN_AUTHORITY)
                            .requestMatchers(STAFF_PATHS).hasAuthority(StaffTokens.MODERATOR_AUTHORITY)
                            // Everything else takes app tokens only, so a staff token cannot act in
                            // the app and staff access stays on the admin page.
                            .anyRequest().access(AuthorizationManagers.allOf(
                                    AuthenticatedAuthorizationManager.authenticated(),
                                    AuthorizationManagers.not(
                                            AuthorityAuthorizationManager.hasAuthority(StaffTokens.STAFF_AUTHORITY))));
                })
                // Every other call needs a valid access token (a JWT we signed), checked by the
                // JwtDecoder bean from the auth feature.
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(staffAwareAuthorities()))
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
