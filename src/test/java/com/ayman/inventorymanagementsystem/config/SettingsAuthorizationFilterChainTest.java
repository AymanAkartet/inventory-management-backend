package com.ayman.inventorymanagementsystem.config;

import com.ayman.inventorymanagementsystem.entity.Role;
import com.ayman.inventorymanagementsystem.security.AuthenticatedUser;
import com.ayman.inventorymanagementsystem.security.JwtTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SettingsAuthorizationFilterChainTest {

    private static final String AUTHORIZATION = "Authorization";
    private static final String BEARER = "Bearer ";
    private static final String APPROVED_ORIGIN = "http://localhost:5173";
    private static final String UNAUTHORIZED_BODY =
            "{\"status\":401,\"message\":\"Unauthorized\"}";
    private static final String FORBIDDEN_BODY =
            "{\"status\":403,\"message\":\"Forbidden\"}";

    private AnnotationConfigWebApplicationContext context;
    private MockMvc mockMvc;
    private TestEndpoints endpoints;

    @BeforeEach
    void setUp() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.register(TestBeans.class, SecurityConfiguration.class);
        context.refresh();

        FilterChainProxy securityFilterChain =
                context.getBean(FilterChainProxy.class);
        endpoints = new TestEndpoints();
        mockMvc = MockMvcBuilders.standaloneSetup(endpoints)
                .addFilters(securityFilterChain)
                .build();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        if (context != null) {
            context.close();
        }
    }

    @Test
    void fivePersonalEndpointsRequireAuthenticationWithExact401Body()
            throws Exception {

        for (Endpoint endpoint : personalEndpoints()) {
            endpoints.reset();
            mockMvc.perform(requestFor(endpoint))
                    .andExpect(status().isUnauthorized())
                    .andExpect(content().json(
                            UNAUTHORIZED_BODY,
                            JsonCompareMode.STRICT
                    ))
                    .andExpect(content().string(UNAUTHORIZED_BODY));
            assertThat(endpoints.invocations.get())
                    .as("%s %s", endpoint.method(), endpoint.path())
                    .isZero();
        }
    }

    @Test
    void everyRoleCanReachItsOwnFivePersonalEndpoints() throws Exception {
        for (Role role : Role.values()) {
            for (Endpoint endpoint : personalEndpoints()) {
                endpoints.reset();
                MvcResult result = mockMvc.perform(
                                requestFor(endpoint)
                                        .header(
                                                AUTHORIZATION,
                                                BEARER + tokenFor(role, 42L)
                                        )
                        )
                        .andExpect(status().is2xxSuccessful())
                        .andReturn();

                assertThat(endpoints.invocations.get())
                        .as("%s %s as %s", endpoint.method(),
                                endpoint.path(), role)
                        .isEqualTo(1);
                if ("/api/settings/personal/password".equals(endpoint.path())) {
                    assertThat(result.getResponse().getStatus()).isEqualTo(204);
                    assertThat(result.getResponse().getContentAsString())
                            .isEmpty();
                } else {
                    assertThat(result.getResponse().getContentAsString())
                            .contains("\"id\":42")
                            .contains("\"role\":\"" + role.name() + "\"");
                }
            }
        }
    }

    @Test
    void companyLanguageEndpointRequiresAuthenticationWithExact401Body()
            throws Exception {

        for (Endpoint endpoint : companyLanguageEndpoints()) {
            endpoints.reset();
            mockMvc.perform(requestFor(endpoint))
                    .andExpect(status().isUnauthorized())
                    .andExpect(content().json(
                            UNAUTHORIZED_BODY,
                            JsonCompareMode.STRICT
                    ))
                    .andExpect(content().string(UNAUTHORIZED_BODY));
            assertThat(endpoints.invocations.get())
                    .as("%s %s", endpoint.method(), endpoint.path())
                    .isZero();
        }
    }

    @Test
    void everyRoleCanReadCompanyLanguageButOnlyAdminCanUpdateIt()
            throws Exception {

        for (Role role : Role.values()) {
            endpoints.reset();
            mockMvc.perform(
                            get("/api/settings/company/language")
                                    .header(
                                            AUTHORIZATION,
                                            BEARER + tokenFor(role, 42L)
                                    )
                    )
                    .andExpect(status().isOk())
                    .andExpect(content().json(
                            "{\"language\":\"EN\",\"direction\":\"ltr\"}",
                            JsonCompareMode.STRICT
                    ));
            assertThat(endpoints.invocations.get())
                    .as("GET /api/settings/company/language as %s", role)
                    .isEqualTo(1);

            endpoints.reset();
            MvcResult result = mockMvc.perform(
                            request(
                                    HttpMethod.PUT,
                                    "/api/settings/company/language"
                            ).header(
                                    AUTHORIZATION,
                                    BEARER + tokenFor(role, 42L)
                            )
                    )
                    .andReturn();

            if (role == Role.ADMIN) {
                assertThat(result.getResponse().getStatus()).isEqualTo(200);
                assertThat(result.getResponse().getContentAsString())
                        .contains("\"language\":\"TR\"")
                        .contains("\"direction\":\"ltr\"");
                assertThat(endpoints.invocations.get())
                        .as("PUT /api/settings/company/language as %s", role)
                        .isEqualTo(1);
            } else {
                assertThat(result.getResponse().getStatus()).isEqualTo(403);
                assertThat(result.getResponse().getContentAsString())
                        .isEqualTo(FORBIDDEN_BODY);
                assertThat(endpoints.invocations.get())
                        .as("PUT /api/settings/company/language as %s", role)
                        .isZero();
            }
        }
    }

    @Test
    void nonPersonalSettingsPathsAndWrongMethodsAreDeniedForAllRolesIncludingAdmin()
            throws Exception {

        List<Endpoint> deniedEndpoints = List.of(
                new Endpoint(HttpMethod.GET, "/api/settings/personal/123"),
                new Endpoint(HttpMethod.PUT, "/api/settings/personal/123"),
                new Endpoint(HttpMethod.DELETE, "/api/settings/personal/123"),
                new Endpoint(HttpMethod.POST, "/api/settings/personal"),
                new Endpoint(HttpMethod.DELETE, "/api/settings/personal"),
                new Endpoint(HttpMethod.DELETE, "/api/settings/personal/regional"),
                new Endpoint(HttpMethod.POST, "/api/settings/personal/regional"),
                new Endpoint(HttpMethod.GET, "/api/settings/personal/profile"),
                new Endpoint(HttpMethod.GET, "/api/settings/personal/password"),
                new Endpoint(HttpMethod.POST, "/api/settings/personal/password"),
                new Endpoint(HttpMethod.HEAD, "/api/settings/personal"),
                new Endpoint(HttpMethod.GET, "/api/settings/company"),
                new Endpoint(HttpMethod.PUT, "/api/settings/company"),
                new Endpoint(HttpMethod.POST, "/api/settings/company/language"),
                new Endpoint(HttpMethod.DELETE, "/api/settings/company/language"),
                new Endpoint(HttpMethod.GET, "/api/settings/company/language/123"),
                new Endpoint(HttpMethod.PUT, "/api/settings/company/language/123"),
                new Endpoint(HttpMethod.GET, "/api/settings"),
                new Endpoint(HttpMethod.POST, "/api/settings")
        );

        for (Endpoint endpoint : deniedEndpoints) {
            for (Role role : Role.values()) {
                endpoints.reset();
                MvcResult result = mockMvc.perform(
                                requestFor(endpoint)
                                        .header(
                                                AUTHORIZATION,
                                                BEARER + tokenFor(role, 42L)
                                        )
                        )
                        .andExpect(status().isForbidden())
                        .andReturn();

                String description = endpoint.method() + " "
                        + endpoint.path() + " as " + role;
                assertThat(result.getResponse().getContentAsString())
                        .as(description)
                        .isEqualTo(FORBIDDEN_BODY);
                assertThat(endpoints.invocations.get())
                        .as(description)
                        .isZero();
            }
        }
    }

    @Test
    void unauthenticatedNonPersonalSettingsPathsReturn401WithoutInvocation()
            throws Exception {

        List<Endpoint> deniedEndpoints = List.of(
                new Endpoint(HttpMethod.GET, "/api/settings/personal/123"),
                new Endpoint(HttpMethod.PUT, "/api/settings/personal/123"),
                new Endpoint(HttpMethod.DELETE, "/api/settings/personal/regional"),
                new Endpoint(HttpMethod.GET, "/api/settings/company"),
                new Endpoint(HttpMethod.GET, "/api/settings")
        );

        for (Endpoint endpoint : deniedEndpoints) {
            endpoints.reset();
            mockMvc.perform(requestFor(endpoint))
                    .andExpect(status().isUnauthorized())
                    .andExpect(content().string(UNAUTHORIZED_BODY));
            assertThat(endpoints.invocations.get()).isZero();
        }
    }

    @Test
    void forgedQueryParametersAndHeadersDoNotChangePersonalPathAuthorization()
            throws Exception {

        endpoints.reset();
        mockMvc.perform(get("/api/settings/personal")
                        .header(
                                AUTHORIZATION,
                                BEARER + tokenFor(Role.MANAGER, 42L)
                        )
                        .header("X-User-Id", "999")
                        .header("X-Account-Id", "999")
                        .header("X-Authenticated-User", "attacker")
                        .param("userId", "999")
                        .param("id", "999")
                        .param("username", "attacker")
                        .param("role", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(content().json(
                        "{\"id\":42,\"username\":\"alice.admin\","
                                + "\"role\":\"MANAGER\"}",
                        JsonCompareMode.STRICT
                ));

        assertThat(endpoints.invocations.get()).isEqualTo(1);
    }

    private static MockHttpServletRequestBuilder requestFor(Endpoint endpoint) {
        return request(endpoint.method(), endpoint.path());
    }

    private static List<Endpoint> personalEndpoints() {
        return List.of(
                new Endpoint(HttpMethod.GET, "/api/settings/personal"),
                new Endpoint(HttpMethod.PUT, "/api/settings/personal/profile"),
                new Endpoint(HttpMethod.PUT, "/api/settings/personal/password"),
                new Endpoint(HttpMethod.GET, "/api/settings/personal/regional"),
                new Endpoint(HttpMethod.PUT, "/api/settings/personal/regional")
        );
    }

    private static List<Endpoint> companyLanguageEndpoints() {
        return List.of(
                new Endpoint(HttpMethod.GET, "/api/settings/company/language"),
                new Endpoint(HttpMethod.PUT, "/api/settings/company/language")
        );
    }

    private static String tokenFor(Role role, Long userId) {
        Instant now = Instant.now();
        Map<String, Object> claims = JwtTestSupport.baseClaims(
                now.minusSeconds(60),
                now.plusSeconds(1800)
        );
        claims.put("sub", userId.toString());
        claims.put("role", role.name());
        return JwtTestSupport.token(claims);
    }

    private record Endpoint(HttpMethod method, String path) {
    }

    @Configuration
    static class TestBeans {

        @Bean
        AppJwtProperties appJwtProperties() {
            AppJwtProperties properties = new AppJwtProperties();
            properties.setSecret(JwtTestSupport.ENCODED_SECRET);
            properties.setIssuer(JwtTestSupport.ISSUER);
            properties.setAccessTtl(JwtTestSupport.ACCESS_TTL);
            return properties;
        }

        @Bean
        AppCorsProperties appCorsProperties() {
            return new AppCorsProperties(APPROVED_ORIGIN);
        }
    }

    @RestController
    static class TestEndpoints {

        private final AtomicInteger invocations = new AtomicInteger();

        private void record() {
            invocations.incrementAndGet();
        }

        private void reset() {
            invocations.set(0);
        }

        private static Map<String, Object> principalSummary() {
            AuthenticatedUser principal = (AuthenticatedUser) SecurityContextHolder
                    .getContext()
                    .getAuthentication()
                    .getPrincipal();
            return Map.of(
                    "id", principal.id(),
                    "username", principal.username(),
                    "role", principal.role().name()
            );
        }

        @GetMapping("/api/settings/personal")
        Map<String, Object> getPersonal() {
            record();
            return principalSummary();
        }

        @PutMapping("/api/settings/personal/profile")
        Map<String, Object> updateProfile() {
            record();
            return principalSummary();
        }

        @PutMapping("/api/settings/personal/password")
        ResponseEntity<Void> changePassword() {
            record();
            return ResponseEntity.noContent().build();
        }

        @GetMapping("/api/settings/personal/regional")
        Map<String, Object> getRegional() {
            record();
            return principalSummary();
        }

        @PutMapping("/api/settings/personal/regional")
        Map<String, Object> updateRegional() {
            record();
            return principalSummary();
        }

        @GetMapping("/api/settings/personal/{userId}")
        Map<String, Object> getPersonalByTarget(@PathVariable Long userId) {
            record();
            return Map.of("target", userId);
        }

        @PutMapping("/api/settings/personal/{userId}")
        Map<String, Object> updatePersonalByTarget(@PathVariable Long userId) {
            record();
            return Map.of("target", userId);
        }

        @DeleteMapping("/api/settings/personal/{userId}")
        ResponseEntity<Void> deletePersonalByTarget(@PathVariable Long userId) {
            record();
            return ResponseEntity.noContent().build();
        }

        @PostMapping("/api/settings/personal")
        Map<String, Object> postPersonal() {
            record();
            return Map.of("created", true);
        }

        @DeleteMapping("/api/settings/personal")
        ResponseEntity<Void> deletePersonal() {
            record();
            return ResponseEntity.noContent().build();
        }

        @DeleteMapping("/api/settings/personal/regional")
        ResponseEntity<Void> deleteRegional() {
            record();
            return ResponseEntity.noContent().build();
        }

        @PostMapping("/api/settings/personal/regional")
        Map<String, Object> postRegional() {
            record();
            return Map.of("created", true);
        }

        @GetMapping("/api/settings/personal/profile")
        Map<String, Object> getProfileWrongMethod() {
            record();
            return Map.of("profile", true);
        }

        @GetMapping("/api/settings/personal/password")
        Map<String, Object> getPasswordWrongMethod() {
            record();
            return Map.of("password", true);
        }

        @PostMapping("/api/settings/personal/password")
        Map<String, Object> postPasswordWrongMethod() {
            record();
            return Map.of("password", true);
        }

        @GetMapping("/api/settings/company")
        Map<String, Object> getCompany() {
            record();
            return Map.of("company", true);
        }

        @PutMapping("/api/settings/company")
        Map<String, Object> updateCompany() {
            record();
            return Map.of("company", true);
        }

        @GetMapping("/api/settings/company/language")
        Map<String, Object> getCompanyLanguage() {
            record();
            return Map.of("language", "EN", "direction", "ltr");
        }

        @PutMapping("/api/settings/company/language")
        Map<String, Object> updateCompanyLanguage() {
            record();
            return Map.of("language", "TR", "direction", "ltr");
        }

        @GetMapping("/api/settings")
        Map<String, Object> settingsRoot() {
            record();
            return Map.of("settings", true);
        }

        @PostMapping("/api/settings")
        Map<String, Object> postSettingsRoot() {
            record();
            return Map.of("settings", true);
        }
    }
}
