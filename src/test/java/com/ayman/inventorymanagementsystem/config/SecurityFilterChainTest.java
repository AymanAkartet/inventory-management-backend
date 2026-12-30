package com.ayman.inventorymanagementsystem.config;

import com.ayman.inventorymanagementsystem.CapturedLogs;
import com.ayman.inventorymanagementsystem.security.AuthenticatedUser;
import com.ayman.inventorymanagementsystem.security.JwtAuthenticationFilter;
import com.ayman.inventorymanagementsystem.security.JwtTestSupport;
import com.ayman.inventorymanagementsystem.security.RestAccessDeniedHandler;
import com.ayman.inventorymanagementsystem.security.RestAuthenticationEntryPoint;
import com.nimbusds.jose.JWSAlgorithm;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SecurityFilterChainTest {

    private static final String AUTHORIZATION = "Authorization";
    private static final String BEARER = "Bearer ";
    private static final String UNAUTHORIZED_BODY =
            "{\"status\":401,\"message\":\"Unauthorized\"}";
    private static final String APPROVED_ORIGIN = "http://localhost:5173";
    private static final String SECOND_APPROVED_ORIGIN =
            "https://app.example.com";

    private AnnotationConfigWebApplicationContext context;
    private MockMvc mockMvc;
    private TestEndpoints endpoints;

    @BeforeEach
    void setUp() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.register(
                TestBeans.class,
                ForbiddenTestBeans.class,
                SecurityConfiguration.class
        );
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
    void loginAndRegistrationRemainPublic() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isCreated());

        assertThat(endpoints.loginInvocations.get()).isEqualTo(1);
        assertThat(endpoints.registerInvocations.get()).isEqualTo(1);
    }

    @Test
    void publicEndpointRulesAreMethodAndPathSpecific() throws Exception {
        mockMvc.perform(get("/api/auth/login"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().string(UNAUTHORIZED_BODY));

        mockMvc.perform(post("/api/auth/register/extra"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().string(UNAUTHORIZED_BODY));

        assertThat(endpoints.loginInvocations.get()).isZero();
        assertThat(endpoints.registerInvocations.get()).isZero();
    }

    @Test
    void otherApiEndpointsRequireAuthenticationWithExact401Body()
            throws Exception {

        for (MockHttpServletRequestBuilder request : List.of(
                get("/api/products"),
                delete("/api/products/1"),
                get("/api/me"),
                get("/api/unknown"))) {

            mockMvc.perform(request)
                    .andExpect(status().isUnauthorized())
                    .andExpect(content().json(
                            UNAUTHORIZED_BODY,
                            JsonCompareMode.STRICT
                    ))
                    .andExpect(content().string(UNAUTHORIZED_BODY))
                    .andExpect(header().string(
                            HttpHeaders.CONTENT_TYPE,
                            allOf(
                                    containsString("application/json"),
                                    containsString("UTF-8")
                            )
                    ));
        }

        assertThat(endpoints.productsInvocations.get()).isZero();
    }

    @Test
    void validTokenAuthenticatesAndReachesControllerWithMinimalPrincipal()
            throws Exception {

        String token = validTokenNow();

        mockMvc.perform(get("/api/products")
                        .header(AUTHORIZATION, BEARER + token))
                .andExpect(status().isOk())
                .andExpect(content().json(
                        "{\"id\":42,\"username\":\"alice.admin\",\"role\":\"MANAGER\"}",
                        JsonCompareMode.STRICT
                ));

        mockMvc.perform(get("/api/me")
                        .header(AUTHORIZATION, BEARER + token))
                .andExpect(status().isOk())
                .andExpect(content().json(
                        "{\"id\":42,\"username\":\"alice.admin\",\"role\":\"MANAGER\"}",
                        JsonCompareMode.STRICT
                ));

        assertThat(endpoints.productsInvocations.get()).isEqualTo(1);
    }

    @Test
    void invalidTokensAreRejectedWithExact401Body() throws Exception {
        for (String token : List.of(
                invalidSignatureToken(),
                wrongAlgorithmToken(),
                expiredToken(),
                futureIssuedAtToken(),
                wrongIssuerToken(),
                missingRoleToken(),
                "not-a-jwt",
                "a.b.c")) {

            mockMvc.perform(get("/api/products")
                            .header(AUTHORIZATION, BEARER + token))
                    .andExpect(status().isUnauthorized())
                    .andExpect(content().string(UNAUTHORIZED_BODY));
        }

        assertThat(endpoints.productsInvocations.get()).isZero();
    }

    @Test
    void missingOrMalformedBearerHeaderIsRejected() throws Exception {
        String validToken = validTokenNow();

        mockMvc.perform(get("/api/products"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().string(UNAUTHORIZED_BODY));

        for (String header : List.of(
                "Bearer",
                "Bearer ",
                "Bearer  " + validToken,
                "Bearer " + validToken + " extra",
                "Basic " + validToken,
                validToken)) {

            mockMvc.perform(get("/api/products")
                            .header(AUTHORIZATION, header))
                    .andExpect(status().isUnauthorized())
                    .andExpect(content().string(UNAUTHORIZED_BODY));
        }

        assertThat(endpoints.productsInvocations.get()).isZero();
    }

    @Test
    void tokenFromQueryParameterOrCookieIsNotAccepted() throws Exception {
        String token = validTokenNow();

        mockMvc.perform(get("/api/products")
                        .param("access_token", token))
                .andExpect(status().isUnauthorized())
                .andExpect(content().string(UNAUTHORIZED_BODY));

        mockMvc.perform(get("/api/products")
                        .param("token", token))
                .andExpect(status().isUnauthorized())
                .andExpect(content().string(UNAUTHORIZED_BODY));

        mockMvc.perform(get("/api/products")
                        .cookie(new Cookie("access_token", token)))
                .andExpect(status().isUnauthorized())
                .andExpect(content().string(UNAUTHORIZED_BODY));

        mockMvc.perform(get("/api/products")
                        .header(AUTHORIZATION, BEARER + token)
                        .param("access_token", token))
                .andExpect(status().isOk());

        assertThat(endpoints.productsInvocations.get()).isEqualTo(1);
    }

    @Test
    void statelessAuthenticationDoesNotCreateSessionOrCookie() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/products")
                        .header(AUTHORIZATION, BEARER + validTokenNow()))
                .andExpect(status().isOk())
                .andReturn();

        assertThat(result.getRequest().getSession(false)).isNull();
        assertThat(result.getResponse().getHeader(HttpHeaders.SET_COOKIE))
                .isNull();
        assertThat(result.getResponse().getCookies()).isEmpty();
    }

    @Test
    void preflightForConfiguredOriginUsesApprovedMethodsHeadersAndNoCredentials()
            throws Exception {

        mockMvc.perform(options("/api/products")
                        .header(HttpHeaders.ORIGIN, APPROVED_ORIGIN)
                        .header(
                                HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD,
                                "GET"
                        )
                        .header(
                                HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS,
                                "Authorization, Content-Type, Accept"
                        ))
                .andExpect(status().isOk())
                .andExpect(header().string(
                        HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN,
                        APPROVED_ORIGIN
                ))
                .andExpect(header().string(
                        HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS,
                        allOf(
                                containsString("GET"),
                                containsString("HEAD"),
                                containsString("POST"),
                                containsString("PUT"),
                                containsString("DELETE")
                        )
                ))
                .andExpect(header().string(
                        HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS,
                        allOf(
                                containsString("Authorization"),
                                containsString("Content-Type"),
                                containsString("Accept")
                        )
                ))
                .andExpect(header().doesNotExist(
                        HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS
                ))
                .andExpect(header().string(
                        HttpHeaders.ACCESS_CONTROL_MAX_AGE,
                        "3600"
                ));

        mockMvc.perform(options("/api/products")
                        .header(
                                HttpHeaders.ORIGIN,
                                SECOND_APPROVED_ORIGIN
                        )
                        .header(
                                HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD,
                                "DELETE"
                        )
                        .header(
                                HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS,
                                "Authorization, Content-Type"
                        ))
                .andExpect(status().isOk())
                .andExpect(header().string(
                        HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN,
                        SECOND_APPROVED_ORIGIN
                ))
                .andExpect(header().string(
                        HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS,
                        containsString("DELETE")
                ));

        assertThat(endpoints.productsInvocations.get()).isZero();
    }

    @Test
    void preflightRejectsDisallowedOriginMethodOrHeader() throws Exception {
        mockMvc.perform(options("/api/products")
                        .header(
                                HttpHeaders.ORIGIN,
                                "https://evil.example.com"
                        )
                        .header(
                                HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD,
                                "GET"
                        ))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(
                        HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN
                ));

        mockMvc.perform(options("/api/products")
                        .header(HttpHeaders.ORIGIN, APPROVED_ORIGIN)
                        .header(
                                HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD,
                                "PATCH"
                        ))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(
                        HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN
                ));

        mockMvc.perform(options("/api/products")
                        .header(HttpHeaders.ORIGIN, APPROVED_ORIGIN)
                        .header(
                                HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD,
                                "GET"
                        )
                        .header(
                                HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS,
                                "X-Custom"
                        ))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(
                        HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN
                ));

        assertThat(endpoints.productsInvocations.get()).isZero();
    }

    @Test
    void disallowedOriginIsRejectedBeforeControllerExecution() throws Exception {
        mockMvc.perform(get("/api/products")
                        .header(
                                HttpHeaders.ORIGIN,
                                "https://evil.example.com"
                        )
                        .header(
                                AUTHORIZATION,
                                BEARER + validTokenNow()
                        ))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(
                        HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN
                ));

        assertThat(endpoints.productsInvocations.get()).isZero();
    }

    @Test
    void allowedOriginsReceiveCorsHeadersAndOverrideMvcCrossOriginFallback()
            throws Exception {

        String token = validTokenNow();

        mockMvc.perform(get("/api/products")
                        .header(HttpHeaders.ORIGIN, APPROVED_ORIGIN)
                        .header(AUTHORIZATION, BEARER + token))
                .andExpect(status().isOk())
                .andExpect(header().string(
                        HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN,
                        APPROVED_ORIGIN
                ))
                .andExpect(header().doesNotExist(
                        HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS
                ));

        mockMvc.perform(get("/api/cross-origin")
                        .header(
                                HttpHeaders.ORIGIN,
                                SECOND_APPROVED_ORIGIN
                        )
                        .header(AUTHORIZATION, BEARER + token))
                .andExpect(status().isOk())
                .andExpect(content().string("ok"))
                .andExpect(header().string(
                        HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN,
                        SECOND_APPROVED_ORIGIN
                ));

        assertThat(endpoints.productsInvocations.get()).isEqualTo(1);
    }

    @Test
    void corsHeadersRemainOnUnauthorizedResponsesForAllowedOrigins()
            throws Exception {

        mockMvc.perform(get("/api/products")
                        .header(HttpHeaders.ORIGIN, APPROVED_ORIGIN))
                .andExpect(status().isUnauthorized())
                .andExpect(content().string(UNAUTHORIZED_BODY))
                .andExpect(header().string(
                        HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN,
                        APPROVED_ORIGIN
                ));
    }

    @Test
    void authenticatedButForbiddenReturnsExact403Body() throws Exception {
        mockMvc.perform(get("/api/forbidden"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().string(UNAUTHORIZED_BODY));

        mockMvc.perform(get("/api/forbidden")
                        .header(AUTHORIZATION, BEARER + validTokenNow()))
                .andExpect(status().isForbidden())
                .andExpect(content().json(
                        "{\"status\":403,\"message\":\"Forbidden\"}",
                        JsonCompareMode.STRICT
                ))
                .andExpect(content().string(
                        "{\"status\":403,\"message\":\"Forbidden\"}"
                ));

        assertThat(endpoints.forbiddenInvocations.get()).isZero();
    }

    @Test
    void securityResponsesAndLogsNeverLeakTokensOrSecrets() throws Exception {
        String validToken = validTokenNow();
        String invalidToken = invalidSignatureToken();

        try (CapturedLogs logs = new CapturedLogs()) {
            MvcResult validResult = mockMvc.perform(get("/api/products")
                            .header(
                                    AUTHORIZATION,
                                    BEARER + validToken
                            ))
                    .andExpect(status().isOk())
                    .andReturn();

            MvcResult invalidResult = mockMvc.perform(get("/api/products")
                            .header(
                                    AUTHORIZATION,
                                    BEARER + invalidToken
                            ))
                    .andExpect(status().isUnauthorized())
                    .andExpect(content().string(UNAUTHORIZED_BODY))
                    .andReturn();

            MvcResult corsResult = mockMvc.perform(get("/api/products")
                            .header(
                                    HttpHeaders.ORIGIN,
                                    "https://evil.example.com"
                            )
                            .header(
                                    AUTHORIZATION,
                                    BEARER + validToken
                            ))
                    .andExpect(status().isForbidden())
                    .andReturn();

            for (MvcResult result : List.of(
                    validResult,
                    invalidResult,
                    corsResult)) {

                assertThat(result.getResponse().getContentAsString())
                        .doesNotContain(
                                validToken,
                                invalidToken,
                                JwtTestSupport.ENCODED_SECRET
                        );
            }

            assertThat(logs.messages()).doesNotContain(
                    validToken,
                    invalidToken,
                    JwtTestSupport.ENCODED_SECRET
            );
        }
    }

    private static String validTokenNow() {
        return JwtTestSupport.token(validClaimsNow());
    }

    private static Map<String, Object> validClaimsNow() {
        Instant now = Instant.now();
        return JwtTestSupport.baseClaims(
                now.minusSeconds(60),
                now.plusSeconds(1800)
        );
    }

    private static String invalidSignatureToken() {
        return JwtTestSupport.sign(
                JWSAlgorithm.HS256,
                JwtTestSupport.differentSecret(),
                validClaimsNow()
        );
    }

    private static String wrongAlgorithmToken() {
        return JwtTestSupport.sign(
                JWSAlgorithm.HS384,
                JwtTestSupport.SECRET_BYTES,
                validClaimsNow()
        );
    }

    private static String expiredToken() {
        Instant now = Instant.now();
        return JwtTestSupport.token(JwtTestSupport.baseClaims(
                now.minusSeconds(120),
                now.minusSeconds(1)
        ));
    }

    private static String futureIssuedAtToken() {
        Instant now = Instant.now();
        return JwtTestSupport.token(JwtTestSupport.baseClaims(
                now.plusSeconds(300),
                now.plusSeconds(1800)
        ));
    }

    private static String wrongIssuerToken() {
        Map<String, Object> claims = validClaimsNow();
        claims.put("iss", "another-issuer");
        return JwtTestSupport.token(claims);
    }

    private static String missingRoleToken() {
        Map<String, Object> claims = validClaimsNow();
        claims.remove("role");
        return JwtTestSupport.token(claims);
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
            return new AppCorsProperties(
                    APPROVED_ORIGIN + ", " + SECOND_APPROVED_ORIGIN
            );
        }
    }

    @Configuration
    static class ForbiddenTestBeans {

        @Bean
        @Order(1)
        SecurityFilterChain forbiddenTestFilterChain(
                HttpSecurity http,
                JwtAuthenticationFilter jwtAuthenticationFilter,
                RestAuthenticationEntryPoint authenticationEntryPoint,
                RestAccessDeniedHandler accessDeniedHandler) throws Exception {

            http
                    .securityMatcher("/api/forbidden")
                    .csrf(AbstractHttpConfigurer::disable)
                    .sessionManagement(session -> session.sessionCreationPolicy(
                            SessionCreationPolicy.STATELESS
                    ))
                    .httpBasic(AbstractHttpConfigurer::disable)
                    .formLogin(AbstractHttpConfigurer::disable)
                    .logout(AbstractHttpConfigurer::disable)
                    .requestCache(AbstractHttpConfigurer::disable)
                    .exceptionHandling(exceptions -> exceptions
                            .authenticationEntryPoint(authenticationEntryPoint)
                            .accessDeniedHandler(accessDeniedHandler))
                    .authorizeHttpRequests(authorize ->
                            authorize.anyRequest().denyAll())
                    .addFilterBefore(
                            jwtAuthenticationFilter,
                            UsernamePasswordAuthenticationFilter.class
                    );

            return http.build();
        }
    }

    @RestController
    static class TestEndpoints {

        private final AtomicInteger loginInvocations = new AtomicInteger();
        private final AtomicInteger registerInvocations = new AtomicInteger();
        private final AtomicInteger productsInvocations = new AtomicInteger();
        private final AtomicInteger forbiddenInvocations = new AtomicInteger();

        @PostMapping("/api/auth/login")
        Map<String, Object> login() {
            loginInvocations.incrementAndGet();
            return Map.of("login", "public");
        }

        @PostMapping("/api/auth/register")
        org.springframework.http.ResponseEntity<Map<String, Object>> register() {
            registerInvocations.incrementAndGet();
            return org.springframework.http.ResponseEntity
                    .status(201)
                    .body(Map.of("register", "public"));
        }

        @GetMapping("/api/products")
        Map<String, Object> products() {
            productsInvocations.incrementAndGet();
            return principalSummary();
        }

        @DeleteMapping("/api/products/{id}")
        org.springframework.http.ResponseEntity<Void> delete(
                @PathVariable long id) {

            return org.springframework.http.ResponseEntity.noContent().build();
        }

        @GetMapping("/api/me")
        Map<String, Object> me() {
            return principalSummary();
        }

        @GetMapping("/api/forbidden")
        Map<String, Object> forbidden() {
            forbiddenInvocations.incrementAndGet();
            return Map.of("forbidden", "reached");
        }

        @CrossOrigin(origins = "http://localhost:5173")
        @GetMapping("/api/cross-origin")
        String crossOrigin() {
            return "ok";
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
    }
}
