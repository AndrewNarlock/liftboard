package com.liftboard.config;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.BDDMockito.given;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.liftboard.common.web.RequestId;
import com.liftboard.common.web.StaffTokens;
import com.liftboard.support.WebLayerTestConfig;
import com.liftboard.system.api.SystemStatusController;
import com.liftboard.system.domain.SystemStatus;
import com.liftboard.system.service.SystemStatusService;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** The API is closed by default, sends hardening headers, and only answers known browser origins. */
@WebMvcTest(controllers = SystemStatusController.class)
@Import(WebLayerTestConfig.class)
@TestPropertySource(properties = "liftboard.cors.allowed-origins=https://admin.liftboard.test")
class SecurityConfigTest {

    private static final String ALLOWED_ORIGIN = "https://admin.liftboard.test";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SystemStatusService systemStatusService;

    @BeforeEach
    void serviceIsUp() {
        given(systemStatusService.check()).willReturn(new SystemStatus("test", Instant.parse("2026-11-11T09:30:00Z")));
    }

    @Test
    void healthIsPublic() throws Exception {
        mockMvc.perform(get("/api/v1/health")).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/users/me", "/api/v1/does-not-exist", "/", "/api/v1/admin/overview",
        "/api/v1/admin/audit-log", "/actuator/env", "/error"})
    void everythingElseNeedsAuthenticationAndDoesNotRevealWhatExists(String path) throws Exception {
        mockMvc.perform(get(path))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.requestId").isString())
                .andExpect(header().exists(RequestId.HEADER));
    }

    @Test
    void theAdminPageIsPublicAndServedWithItsOwnStrictPolicy() throws Exception {
        mockMvc.perform(get("/admin/index.html"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Security-Policy", containsString("default-src 'none'")))
                .andExpect(header().string("Content-Security-Policy", containsString("script-src 'self';")))
                .andExpect(header().string("Content-Security-Policy", containsString("connect-src 'self';")))
                .andExpect(header().string("Content-Security-Policy", containsString("frame-ancestors 'none'")))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                // Signed media URLs come from another origin, so the page must not require CORP on them.
                .andExpect(header().doesNotExist("Cross-Origin-Embedder-Policy"));
        mockMvc.perform(get("/admin/app.js")).andExpect(status().isOk());
        mockMvc.perform(get("/admin"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string(HttpHeaders.LOCATION, containsString("/admin/index.html")));
    }

    @Test
    void theAdminPageOnlyServesReads() throws Exception {
        mockMvc.perform(post("/admin/index.html")).andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/admin/app.js")).andExpect(status().isUnauthorized());
    }

    @Test
    void staffSignInIsPublic() throws Exception {
        // No controller in this slice, so a request that passes security ends as a 404, not a 401.
        mockMvc.perform(post("/api/v1/admin/auth/sign-in").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void anAppTokenCannotReachTheAdminApi() throws Exception {
        mockMvc.perform(get("/api/v1/admin/overview").with(appToken())).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/admin/audit-log").with(appToken())).andExpect(status().isForbidden());
    }

    @Test
    void aStaffTokenReachesTheAdminApiButNothingElse() throws Exception {
        mockMvc.perform(get("/api/v1/admin/overview").with(staffToken("MODERATOR"))).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/users/me").with(staffToken("MODERATOR"))).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/lifts").with(staffToken("ADMIN")).contentType(MediaType.APPLICATION_JSON)
                .content("{}")).andExpect(status().isForbidden());
    }

    @Test
    void onlyAnAdminCanReadTheAuditLog() throws Exception {
        mockMvc.perform(get("/api/v1/admin/audit-log").with(staffToken("MODERATOR"))).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/admin/audit-log").with(staffToken("ADMIN"))).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/admin/overview").with(staffToken("ADMIN"))).andExpect(status().isNotFound());
    }

    private static JwtRequestPostProcessor appToken() {
        return jwt().jwt(token -> token.subject(UUID.randomUUID().toString()))
                .authorities(SecurityConfig.staffAuthorities());
    }

    private static JwtRequestPostProcessor staffToken(String role) {
        return jwt().jwt(token -> token.subject(UUID.randomUUID().toString())
                        .claim(StaffTokens.SCOPE_CLAIM, StaffTokens.STAFF_SCOPE)
                        .claim(StaffTokens.ROLE_CLAIM, role))
                .authorities(SecurityConfig.staffAuthorities());
    }

    @Test
    void onlyGetIsPublicOnThePublicPaths() throws Exception {
        mockMvc.perform(post("/api/v1/health")).andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/v1/health")).andExpect(status().isUnauthorized());
    }

    @Test
    void anonymousWritesAreRejectedAsUnauthenticatedNotAsCsrfFailures() throws Exception {
        mockMvc.perform(post("/api/v1/lifts").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    @WithMockUser
    void authenticatedCallToAnUnknownPathIsAPlain404() throws Exception {
        mockMvc.perform(get("/api/v1/does-not-exist"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void responsesCarryHardeningHeaders() throws Exception {
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(header().string("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'"))
                .andExpect(header().string("Permissions-Policy", "camera=(), geolocation=(), microphone=()"))
                .andExpect(header().string("Cross-Origin-Resource-Policy", "same-origin"))
                .andExpect(header().string("Cross-Origin-Opener-Policy", "same-origin"))
                .andExpect(header().string("Cross-Origin-Embedder-Policy", "require-corp"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")));
    }

    @Test
    void hstsIsSentOverHttpsOnly() throws Exception {
        mockMvc.perform(get("/api/v1/health").secure(true))
                .andExpect(header().string("Strict-Transport-Security", "max-age=31536000 ; includeSubDomains"));
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(header().doesNotExist("Strict-Transport-Security"));
    }

    @Test
    void noSessionCookieIsEverSet() throws Exception {
        mockMvc.perform(get("/api/v1/health")).andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
        mockMvc.perform(get("/api/v1/users/me")).andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
    }

    @Test
    void preflightFromAConfiguredOriginIsAllowed() throws Exception {
        mockMvc.perform(options("/api/v1/health")
                        .header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "authorization"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, ALLOWED_ORIGIN))
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "https://evil.example",
        "http://admin.liftboard.test",          // right host, wrong scheme
        "https://admin.liftboard.test.evil.example",
        "null",
    })
    void preflightFromAnyOtherOriginIsRefused(String origin) throws Exception {
        mockMvc.perform(options("/api/v1/health")
                        .header(HttpHeaders.ORIGIN, origin)
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    @Test
    void aCrossOriginRequestFromAnUnknownOriginGetsNoCorsHeaders() throws Exception {
        mockMvc.perform(get("/api/v1/health").header(HttpHeaders.ORIGIN, "https://evil.example"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }
}
