package com.ayman.inventorymanagementsystem.config;

import com.ayman.inventorymanagementsystem.CapturedLogs;
import com.ayman.inventorymanagementsystem.entity.Role;
import com.ayman.inventorymanagementsystem.security.JwtTestSupport;
import jakarta.servlet.DispatcherType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockServletContext;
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
import org.springframework.security.web.FilterChainProxy;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RoleAuthorizationFilterChainTest {

    private static final String AUTHORIZATION = "Authorization";
    private static final String BEARER = "Bearer ";
    private static final String APPROVED_ORIGIN = "http://localhost:5173";
    private static final String UNAUTHORIZED_BODY =
            "{\"status\":401,\"message\":\"Unauthorized\"}";
    private static final String FORBIDDEN_BODY =
            "{\"status\":403,\"message\":\"Forbidden\"}";

    private static final Set<Role> ALL_ROLES =
            EnumSet.allOf(Role.class);
    private static final Set<Role> ADMIN_ONLY =
            EnumSet.of(Role.ADMIN);
    private static final Set<Role> ADMIN_MANAGER =
            EnumSet.of(Role.ADMIN, Role.MANAGER);
    private static final Set<Role> ADMIN_MANAGER_STOCK_KEEPER =
            EnumSet.of(Role.ADMIN, Role.MANAGER, Role.STOCK_KEEPER);

    private AnnotationConfigWebApplicationContext context;
    private MockMvc mockMvc;
    private TestEndpoints endpoints;

    @BeforeEach
    void setUp() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.register(TestBeans.class, SecurityConfiguration.class);
        context.refresh();

        FilterChainProxy securityFilterChain = context.getBean(FilterChainProxy.class);
        endpoints = new TestEndpoints();
        mockMvc = MockMvcBuilders.standaloneSetup(endpoints)
                .addFilters(securityFilterChain)
                .build();
    }

    @AfterEach
    void tearDown() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
        if (context != null) {
            context.close();
        }
    }

    @Test
    void publicEndpointsRemainPublicAndReachControllers() throws Exception {
        for (Endpoint endpoint : publicEndpoints()) {
            endpoints.reset();
            mockMvc.perform(requestFor(endpoint))
                    .andExpect(status().is2xxSuccessful());
            assertThat(endpoints.invocations.get())
                    .as("%s %s", endpoint.method(), endpoint.path())
                    .isEqualTo(1);
        }
    }

    @Test
    void everyProtectedEndpointRequiresAuthenticationWithExact401Body()
            throws Exception {

        for (Endpoint endpoint : protectedEndpoints()) {
            endpoints.reset();
            MvcResult result = mockMvc.perform(requestFor(endpoint))
                    .andExpect(status().isUnauthorized())
                    .andExpect(content().json(UNAUTHORIZED_BODY, JsonCompareMode.STRICT))
                    .andExpect(content().string(UNAUTHORIZED_BODY))
                    .andReturn();

            assertThat(endpoints.invocations.get())
                    .as("%s %s", endpoint.method(), endpoint.path())
                    .isZero();
            assertThat(result.getResponse().getContentAsString())
                    .doesNotContain(JwtTestSupport.ENCODED_SECRET);
        }
    }

    @Test
    void everyRoleMatchesApprovedPermissionMatrixForEveryEndpoint()
            throws Exception {

        for (Endpoint endpoint : protectedEndpoints()) {
            for (Role role : Role.values()) {
                endpoints.reset();
                MvcResult result = mockMvc.perform(
                                requestFor(endpoint)
                                        .header(
                                                AUTHORIZATION,
                                                BEARER + tokenFor(role)
                                        )
                        )
                        .andReturn();

                String description = endpoint.method() + " "
                        + endpoint.path() + " as " + role;

                if (endpoint.allowedRoles().contains(role)) {
                    assertThat(result.getResponse().getStatus())
                            .as(description)
                            .isBetween(200, 299);
                    assertThat(endpoints.invocations.get())
                            .as(description)
                            .isEqualTo(1);
                } else {
                    assertThat(result.getResponse().getStatus())
                            .as(description)
                            .isEqualTo(403);
                    assertThat(result.getResponse().getContentAsString())
                            .as(description)
                            .isEqualTo(FORBIDDEN_BODY);
                    assertThat(endpoints.invocations.get())
                            .as(description)
                            .isZero();
                }
            }
        }
    }

    @Test
    void reportGetAndHeadEndpointsShareAdminManagerRestriction() throws Exception {
        List<String> reportPaths = List.of(
                "/api/reports/financial",
                "/api/reports/financial/pdf",
                "/api/reports/financial/excel",
                "/api/reports/inventory-valuation",
                "/api/reports/inventory-valuation/pdf",
                "/api/reports/inventory-valuation/excel",
                "/api/reports/detailed-sales"
        );

        for (String path : reportPaths) {
            for (HttpMethod method : List.of(HttpMethod.GET, HttpMethod.HEAD)) {
                for (Role role : Role.values()) {
                    endpoints.reset();
                    MvcResult result = mockMvc.perform(
                                    request(method, path)
                                            .header(
                                                    AUTHORIZATION,
                                                    BEARER + tokenFor(role)
                                            )
                            )
                            .andReturn();

                    String description = method + " " + path + " as " + role;
                    if (role == Role.ADMIN || role == Role.MANAGER) {
                        assertThat(result.getResponse().getStatus())
                                .as(description)
                                .isEqualTo(200);
                        assertThat(endpoints.invocations.get())
                                .as(description)
                                .isEqualTo(1);
                    } else {
                        assertThat(result.getResponse().getStatus())
                                .as(description)
                                .isEqualTo(403);
                        assertThat(result.getResponse().getContentAsString())
                                .as(description)
                                .isEqualTo(FORBIDDEN_BODY);
                        assertThat(endpoints.invocations.get())
                                .as(description)
                                .isZero();
                    }
                }
            }
        }
    }

    @Test
    void usersExactPathAndSubtreeAreAdminOnlyForEveryMethod() throws Exception {
        List<Endpoint> userEndpoints = List.of(
                new Endpoint(HttpMethod.GET, "/api/users", ADMIN_ONLY),
                new Endpoint(HttpMethod.HEAD, "/api/users", ADMIN_ONLY),
                new Endpoint(HttpMethod.GET, "/api/users/1", ADMIN_ONLY),
                new Endpoint(HttpMethod.POST, "/api/users", ADMIN_ONLY),
                new Endpoint(HttpMethod.PUT, "/api/users/1", ADMIN_ONLY),
                new Endpoint(HttpMethod.DELETE, "/api/users/1", ADMIN_ONLY)
        );

        for (Endpoint endpoint : userEndpoints) {
            for (Role role : Role.values()) {
                endpoints.reset();
                MvcResult result = mockMvc.perform(
                                requestFor(endpoint)
                                        .header(
                                                AUTHORIZATION,
                                                BEARER + tokenFor(role)
                                        )
                        )
                        .andReturn();

                String description = endpoint.method() + " "
                        + endpoint.path() + " as " + role;
                if (role == Role.ADMIN) {
                    assertThat(result.getResponse().getStatus())
                            .as(description)
                            .isBetween(200, 299);
                    assertThat(endpoints.invocations.get())
                            .as(description)
                            .isEqualTo(1);
                } else {
                    assertThat(result.getResponse().getStatus())
                            .as(description)
                            .isEqualTo(403);
                    assertThat(result.getResponse().getContentAsString())
                            .as(description)
                            .isEqualTo(FORBIDDEN_BODY);
                    assertThat(endpoints.invocations.get())
                            .as(description)
                            .isZero();
                }
            }
        }
    }

    @Test
    void usersNestedAndTrailingSlashPathsRemainAdminOnly() throws Exception {
        for (String path : List.of(
                "/api/users/",
                "/api/users/1/",
                "/api/users/1/roles"
        )) {
            for (Role role : List.of(
                    Role.MANAGER,
                    Role.STOCK_KEEPER,
                    Role.VIEWER
            )) {
                endpoints.reset();
                mockMvc.perform(get(path)
                                .header(
                                        AUTHORIZATION,
                                        BEARER + tokenFor(role)
                                ))
                        .andExpect(status().isForbidden())
                        .andExpect(content().string(FORBIDDEN_BODY));
                assertThat(endpoints.invocations.get())
                        .as("GET %s as %s", path, role)
                        .isZero();
            }

            endpoints.reset();
            MvcResult adminResult = mockMvc.perform(get(path)
                            .header(
                                    AUTHORIZATION,
                                    BEARER + tokenFor(Role.ADMIN)
                            ))
                    .andReturn();
            assertThat(adminResult.getResponse().getStatus())
                    .as("GET %s as ADMIN", path)
                    .isNotIn(401, 403);
            assertThat(adminResult.getResponse().getContentAsString())
                    .isNotEqualTo(FORBIDDEN_BODY);
        }
    }

    @Test
    void deleteMatchersPrecedeBroadApiMatcherForAllApiPaths() throws Exception {
        for (Role role : List.of(
                Role.MANAGER,
                Role.STOCK_KEEPER,
                Role.VIEWER
        )) {
            endpoints.reset();
            mockMvc.perform(request(HttpMethod.DELETE, "/api/unmapped/1")
                            .header(AUTHORIZATION, BEARER + tokenFor(role)))
                    .andExpect(status().isForbidden())
                    .andExpect(content().string(FORBIDDEN_BODY));
            assertThat(endpoints.invocations.get()).isZero();
        }

        endpoints.reset();
        mockMvc.perform(request(HttpMethod.DELETE, "/api/unmapped/1")
                        .header(
                                AUTHORIZATION,
                                BEARER + tokenFor(Role.ADMIN)
                        ))
                .andExpect(status().isNoContent());
        assertThat(endpoints.invocations.get()).isEqualTo(1);
    }

    @Test
    void anyRequestOutsideApiIsDeniedByDefault() throws Exception {
        endpoints.reset();
        mockMvc.perform(get("/internal/health"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().string(UNAUTHORIZED_BODY));
        assertThat(endpoints.invocations.get()).isZero();

        for (Role role : Role.values()) {
            endpoints.reset();
            mockMvc.perform(get("/internal/health")
                            .header(AUTHORIZATION, BEARER + tokenFor(role)))
                    .andExpect(status().isForbidden())
                    .andExpect(content().string(FORBIDDEN_BODY));
            assertThat(endpoints.invocations.get()).isZero();
        }
    }

    @Test
    void internalErrorDispatchRemainsPermittedWhileDirectErrorIsDenied()
            throws Exception {

        endpoints.reset();
        mockMvc.perform(get("/error").with(request -> {
                    request.setDispatcherType(DispatcherType.ERROR);
                    return request;
                }))
                .andExpect(status().isOk());
        assertThat(endpoints.invocations.get()).isEqualTo(1);

        endpoints.reset();
        mockMvc.perform(get("/error"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().string(UNAUTHORIZED_BODY));
        assertThat(endpoints.invocations.get()).isZero();

        endpoints.reset();
        mockMvc.perform(get("/error")
                        .header(AUTHORIZATION, BEARER + tokenFor(Role.ADMIN)))
                .andExpect(status().isForbidden())
                .andExpect(content().string(FORBIDDEN_BODY));
        assertThat(endpoints.invocations.get()).isZero();
    }

    @Test
    void corsPreflightAndApprovedOriginsRemainFunctional() throws Exception {
        mockMvc.perform(options("/api/users")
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
                ));

        mockMvc.perform(options("/api/users")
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

        endpoints.reset();
        mockMvc.perform(get("/api/users")
                        .header(HttpHeaders.ORIGIN, APPROVED_ORIGIN)
                        .header(
                                AUTHORIZATION,
                                BEARER + tokenFor(Role.ADMIN)
                        ))
                .andExpect(status().isOk())
                .andExpect(header().string(
                        HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN,
                        APPROVED_ORIGIN
                ));
        assertThat(endpoints.invocations.get()).isEqualTo(1);

        for (Role forbiddenRole : List.of(
                Role.MANAGER,
                Role.STOCK_KEEPER,
                Role.VIEWER
        )) {
            endpoints.reset();
            mockMvc.perform(get("/api/users")
                            .header(HttpHeaders.ORIGIN, APPROVED_ORIGIN)
                            .header(
                                    AUTHORIZATION,
                                    BEARER + tokenFor(forbiddenRole)
                            ))
                    .andExpect(status().isForbidden())
                    .andExpect(content().string(FORBIDDEN_BODY))
                    .andExpect(header().string(
                            HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN,
                            APPROVED_ORIGIN
                    ));
            assertThat(endpoints.invocations.get()).isZero();
        }
    }

    @Test
    void forbiddenResponsesAndLogsNeverLeakTokensOrSecrets() throws Exception {
        String token = tokenFor(Role.MANAGER);

        try (CapturedLogs logs = new CapturedLogs()) {
            MvcResult result = mockMvc.perform(
                            request(HttpMethod.DELETE, "/api/products/1")
                                    .header(AUTHORIZATION, BEARER + token)
                    )
                    .andExpect(status().isForbidden())
                    .andExpect(content().json(
                            FORBIDDEN_BODY,
                            JsonCompareMode.STRICT
                    ))
                    .andReturn();

            assertThat(result.getResponse().getContentAsString())
                    .doesNotContain(
                            token,
                            JwtTestSupport.ENCODED_SECRET,
                            "passwordHash"
                    );
            assertThat(logs.messages()).doesNotContain(
                    token,
                    JwtTestSupport.ENCODED_SECRET
            );
        }
    }

    private static MockHttpServletRequestBuilder requestFor(Endpoint endpoint) {
        return request(endpoint.method(), endpoint.path());
    }

    private static List<Endpoint> publicEndpoints() {
        return List.of(
                new Endpoint(HttpMethod.POST, "/api/auth/login", Set.of()),
                new Endpoint(HttpMethod.POST, "/api/auth/register", Set.of())
        );
    }

    private static List<Endpoint> protectedEndpoints() {
        List<Endpoint> endpoints = new ArrayList<>();
        endpoints.add(new Endpoint(HttpMethod.GET, "/api/auth/me", ALL_ROLES));
        endpoints.add(new Endpoint(HttpMethod.GET, "/api/dashboard", ALL_ROLES));

        endpoints.add(new Endpoint(HttpMethod.GET, "/api/products", ALL_ROLES));
        endpoints.add(new Endpoint(HttpMethod.GET, "/api/products/low-stock", ALL_ROLES));
        endpoints.add(new Endpoint(HttpMethod.GET, "/api/products/1", ALL_ROLES));
        endpoints.add(new Endpoint(HttpMethod.POST, "/api/products", ADMIN_MANAGER));
        endpoints.add(new Endpoint(HttpMethod.PUT, "/api/products/1", ADMIN_MANAGER));
        endpoints.add(new Endpoint(HttpMethod.DELETE, "/api/products/1", ADMIN_ONLY));

        endpoints.add(new Endpoint(HttpMethod.GET, "/api/categories", ALL_ROLES));
        endpoints.add(new Endpoint(HttpMethod.GET, "/api/categories/1", ALL_ROLES));
        endpoints.add(new Endpoint(HttpMethod.POST, "/api/categories", ADMIN_MANAGER));
        endpoints.add(new Endpoint(HttpMethod.PUT, "/api/categories/1", ADMIN_MANAGER));
        endpoints.add(new Endpoint(HttpMethod.DELETE, "/api/categories/1", ADMIN_ONLY));

        endpoints.add(new Endpoint(HttpMethod.GET, "/api/customers", ALL_ROLES));
        endpoints.add(new Endpoint(HttpMethod.GET, "/api/customers/1", ALL_ROLES));
        endpoints.add(new Endpoint(HttpMethod.POST, "/api/customers", ADMIN_MANAGER));
        endpoints.add(new Endpoint(HttpMethod.PUT, "/api/customers/1", ADMIN_MANAGER));
        endpoints.add(new Endpoint(HttpMethod.DELETE, "/api/customers/1", ADMIN_ONLY));

        endpoints.add(new Endpoint(HttpMethod.GET, "/api/suppliers", ALL_ROLES));
        endpoints.add(new Endpoint(HttpMethod.GET, "/api/suppliers/1", ALL_ROLES));
        endpoints.add(new Endpoint(HttpMethod.POST, "/api/suppliers", ADMIN_MANAGER));
        endpoints.add(new Endpoint(HttpMethod.PUT, "/api/suppliers/1", ADMIN_MANAGER));
        endpoints.add(new Endpoint(HttpMethod.DELETE, "/api/suppliers/1", ADMIN_ONLY));

        endpoints.add(new Endpoint(HttpMethod.GET, "/api/purchases", ALL_ROLES));
        endpoints.add(new Endpoint(HttpMethod.GET, "/api/purchases/1", ALL_ROLES));
        endpoints.add(new Endpoint(HttpMethod.POST, "/api/purchases", ADMIN_MANAGER));
        endpoints.add(new Endpoint(
                HttpMethod.PUT,
                "/api/purchases/1/receive",
                ADMIN_MANAGER_STOCK_KEEPER
        ));
        endpoints.add(new Endpoint(
                HttpMethod.PUT,
                "/api/purchases/1/cancel",
                ADMIN_MANAGER
        ));

        endpoints.add(new Endpoint(HttpMethod.GET, "/api/sales", ALL_ROLES));
        endpoints.add(new Endpoint(HttpMethod.GET, "/api/sales/1", ALL_ROLES));
        endpoints.add(new Endpoint(HttpMethod.POST, "/api/sales", ADMIN_MANAGER));
        endpoints.add(new Endpoint(
                HttpMethod.PUT,
                "/api/sales/1/complete",
                ADMIN_MANAGER_STOCK_KEEPER
        ));
        endpoints.add(new Endpoint(
                HttpMethod.PUT,
                "/api/sales/1/cancel",
                ADMIN_MANAGER
        ));

        endpoints.add(new Endpoint(HttpMethod.GET, "/api/stock-movements", ALL_ROLES));
        endpoints.add(new Endpoint(
                HttpMethod.GET,
                "/api/stock-movements/product/1",
                ALL_ROLES
        ));
        endpoints.add(new Endpoint(
                HttpMethod.POST,
                "/api/stock-movements/product/1",
                ADMIN_MANAGER_STOCK_KEEPER
        ));

        for (String reportPath : List.of(
                "/api/reports/financial",
                "/api/reports/financial/pdf",
                "/api/reports/financial/excel",
                "/api/reports/inventory-valuation",
                "/api/reports/inventory-valuation/pdf",
                "/api/reports/inventory-valuation/excel",
                "/api/reports/detailed-sales"
        )) {
            endpoints.add(new Endpoint(
                    HttpMethod.GET,
                    reportPath,
                    ADMIN_MANAGER
            ));
        }

        endpoints.add(new Endpoint(HttpMethod.GET, "/api/users", ADMIN_ONLY));
        endpoints.add(new Endpoint(HttpMethod.GET, "/api/users/1", ADMIN_ONLY));
        endpoints.add(new Endpoint(HttpMethod.POST, "/api/users", ADMIN_ONLY));
        endpoints.add(new Endpoint(HttpMethod.PUT, "/api/users/1", ADMIN_ONLY));
        endpoints.add(new Endpoint(HttpMethod.DELETE, "/api/users/1", ADMIN_ONLY));

        return endpoints;
    }

    private static String tokenFor(Role role) {
        Instant now = Instant.now();
        Map<String, Object> claims = JwtTestSupport.baseClaims(
                now.minusSeconds(60),
                now.plusSeconds(1800)
        );
        claims.put("role", role.name());
        return JwtTestSupport.token(claims);
    }

    private record Endpoint(HttpMethod method, String path, Set<Role> allowedRoles) {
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

        @PostMapping("/api/auth/login")
        Map<String, Object> login() {
            record();
            return Map.of("login", "ok");
        }

        @PostMapping("/api/auth/register")
        ResponseEntity<Map<String, Object>> register() {
            record();
            return ResponseEntity.status(201).body(Map.of("register", "ok"));
        }

        @GetMapping("/api/auth/me")
        Map<String, Object> me() {
            record();
            return Map.of("me", "ok");
        }

        @GetMapping("/api/dashboard")
        Map<String, Object> dashboard() {
            record();
            return Map.of("dashboard", "ok");
        }

        @GetMapping("/api/products")
        Map<String, Object> products() {
            record();
            return Map.of("products", "ok");
        }

        @GetMapping("/api/products/low-stock")
        Map<String, Object> lowStock() {
            record();
            return Map.of("lowStock", "ok");
        }

        @GetMapping("/api/products/{id}")
        Map<String, Object> productById(@PathVariable Long id) {
            record();
            return Map.of("product", id);
        }

        @PostMapping("/api/products")
        Map<String, Object> createProduct() {
            record();
            return Map.of("created", "product");
        }

        @PutMapping("/api/products/{id}")
        Map<String, Object> updateProduct(@PathVariable Long id) {
            record();
            return Map.of("updated", id);
        }

        @DeleteMapping("/api/products/{id}")
        ResponseEntity<Void> deleteProduct(@PathVariable Long id) {
            record();
            return ResponseEntity.noContent().build();
        }

        @GetMapping("/api/categories")
        Map<String, Object> categories() {
            record();
            return Map.of("categories", "ok");
        }

        @GetMapping("/api/categories/{id}")
        Map<String, Object> categoryById(@PathVariable Long id) {
            record();
            return Map.of("category", id);
        }

        @PostMapping("/api/categories")
        Map<String, Object> createCategory() {
            record();
            return Map.of("created", "category");
        }

        @PutMapping("/api/categories/{id}")
        Map<String, Object> updateCategory(@PathVariable Long id) {
            record();
            return Map.of("updated", id);
        }

        @DeleteMapping("/api/categories/{id}")
        ResponseEntity<Void> deleteCategory(@PathVariable Long id) {
            record();
            return ResponseEntity.noContent().build();
        }

        @GetMapping("/api/customers")
        Map<String, Object> customers() {
            record();
            return Map.of("customers", "ok");
        }

        @GetMapping("/api/customers/{id}")
        Map<String, Object> customerById(@PathVariable Long id) {
            record();
            return Map.of("customer", id);
        }

        @PostMapping("/api/customers")
        Map<String, Object> createCustomer() {
            record();
            return Map.of("created", "customer");
        }

        @PutMapping("/api/customers/{id}")
        Map<String, Object> updateCustomer(@PathVariable Long id) {
            record();
            return Map.of("updated", id);
        }

        @DeleteMapping("/api/customers/{id}")
        ResponseEntity<Void> deleteCustomer(@PathVariable Long id) {
            record();
            return ResponseEntity.noContent().build();
        }

        @GetMapping("/api/suppliers")
        Map<String, Object> suppliers() {
            record();
            return Map.of("suppliers", "ok");
        }

        @GetMapping("/api/suppliers/{id}")
        Map<String, Object> supplierById(@PathVariable Long id) {
            record();
            return Map.of("supplier", id);
        }

        @PostMapping("/api/suppliers")
        Map<String, Object> createSupplier() {
            record();
            return Map.of("created", "supplier");
        }

        @PutMapping("/api/suppliers/{id}")
        Map<String, Object> updateSupplier(@PathVariable Long id) {
            record();
            return Map.of("updated", id);
        }

        @DeleteMapping("/api/suppliers/{id}")
        ResponseEntity<Void> deleteSupplier(@PathVariable Long id) {
            record();
            return ResponseEntity.noContent().build();
        }

        @GetMapping("/api/purchases")
        Map<String, Object> purchases() {
            record();
            return Map.of("purchases", "ok");
        }

        @GetMapping("/api/purchases/{id}")
        Map<String, Object> purchaseById(@PathVariable Long id) {
            record();
            return Map.of("purchase", id);
        }

        @PostMapping("/api/purchases")
        Map<String, Object> createPurchase() {
            record();
            return Map.of("created", "purchase");
        }

        @PutMapping("/api/purchases/{id}/receive")
        Map<String, Object> receivePurchase(@PathVariable Long id) {
            record();
            return Map.of("received", id);
        }

        @PutMapping("/api/purchases/{id}/cancel")
        Map<String, Object> cancelPurchase(@PathVariable Long id) {
            record();
            return Map.of("cancelled", id);
        }

        @GetMapping("/api/sales")
        Map<String, Object> sales() {
            record();
            return Map.of("sales", "ok");
        }

        @GetMapping("/api/sales/{id}")
        Map<String, Object> saleById(@PathVariable Long id) {
            record();
            return Map.of("sale", id);
        }

        @PostMapping("/api/sales")
        Map<String, Object> createSale() {
            record();
            return Map.of("created", "sale");
        }

        @PutMapping("/api/sales/{id}/complete")
        Map<String, Object> completeSale(@PathVariable Long id) {
            record();
            return Map.of("completed", id);
        }

        @PutMapping("/api/sales/{id}/cancel")
        Map<String, Object> cancelSale(@PathVariable Long id) {
            record();
            return Map.of("cancelled", id);
        }

        @GetMapping("/api/stock-movements")
        Map<String, Object> stockMovements() {
            record();
            return Map.of("movements", "ok");
        }

        @GetMapping("/api/stock-movements/product/{productId}")
        Map<String, Object> stockMovementsByProduct(@PathVariable Long productId) {
            record();
            return Map.of("movements", productId);
        }

        @PostMapping("/api/stock-movements/product/{productId}")
        Map<String, Object> createStockMovement(@PathVariable Long productId) {
            record();
            return Map.of("movement", productId);
        }

        @GetMapping({
                "/api/reports/financial",
                "/api/reports/financial/pdf",
                "/api/reports/financial/excel",
                "/api/reports/inventory-valuation",
                "/api/reports/inventory-valuation/pdf",
                "/api/reports/inventory-valuation/excel",
                "/api/reports/detailed-sales"
        })
        Map<String, Object> reports() {
            record();
            return Map.of("report", "ok");
        }

        @GetMapping("/api/users")
        Map<String, Object> users() {
            record();
            return Map.of("users", "ok");
        }

        @GetMapping("/api/users/{id}")
        Map<String, Object> userById(@PathVariable Long id) {
            record();
            return Map.of("user", id);
        }

        @PostMapping("/api/users")
        Map<String, Object> createUser() {
            record();
            return Map.of("created", "user");
        }

        @PutMapping("/api/users/{id}")
        Map<String, Object> updateUser(@PathVariable Long id) {
            record();
            return Map.of("updated", id);
        }

        @DeleteMapping("/api/users/{id}")
        ResponseEntity<Void> deleteUser(@PathVariable Long id) {
            record();
            return ResponseEntity.noContent().build();
        }

        @DeleteMapping("/api/unmapped/{id}")
        ResponseEntity<Void> deleteUnmapped(@PathVariable Long id) {
            record();
            return ResponseEntity.noContent().build();
        }

        @GetMapping("/internal/health")
        Map<String, Object> internalHealth() {
            record();
            return Map.of("health", "ok");
        }

        @GetMapping("/error")
        Map<String, Object> error() {
            record();
            return Map.of("error", "handled");
        }
    }
}
