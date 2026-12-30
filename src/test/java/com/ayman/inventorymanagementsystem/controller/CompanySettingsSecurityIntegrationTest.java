package com.ayman.inventorymanagementsystem.controller;

import com.ayman.inventorymanagementsystem.config.AppCorsProperties;
import com.ayman.inventorymanagementsystem.config.AppJwtProperties;
import com.ayman.inventorymanagementsystem.config.SecurityConfiguration;
import com.ayman.inventorymanagementsystem.entity.Language;
import com.ayman.inventorymanagementsystem.entity.RegionalSettings;
import com.ayman.inventorymanagementsystem.entity.Role;
import com.ayman.inventorymanagementsystem.repository.RegionalSettingsRepository;
import com.ayman.inventorymanagementsystem.security.JwtTestSupport;
import com.ayman.inventorymanagementsystem.service.CompanySettingsService;
import com.nimbusds.jose.JWSAlgorithm;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Exercises the real Spring Security filter chain, company settings
 * controller, service, DTO validation, and exception handling against a
 * mocked repository. No database or SQL execution is performed here.
 */
class CompanySettingsSecurityIntegrationTest {

    private static final String AUTHORIZATION = "Authorization";
    private static final String BEARER = "Bearer ";
    private static final String ENDPOINT = "/api/settings/company/language";
    private static final String UNAUTHORIZED_BODY =
            "{\"status\":401,\"message\":\"Unauthorized\"}";
    private static final String FORBIDDEN_BODY =
            "{\"status\":403,\"message\":\"Forbidden\"}";
    private static final String SERVER_ERROR_BODY =
            "{\"status\":500,\"message\":\"An unexpected error occurred.\"}";

    private AnnotationConfigWebApplicationContext context;
    private MockMvc mockMvc;
    private RegionalSettingsRepository regionalSettingsRepository;

    @BeforeEach
    void setUp() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.register(TestBeans.class, SecurityConfiguration.class);
        context.refresh();

        FilterChainProxy securityFilterChain =
                context.getBean(FilterChainProxy.class);
        regionalSettingsRepository = mock(RegionalSettingsRepository.class);
        CompanySettingsService service =
                new CompanySettingsService(regionalSettingsRepository);

        mockMvc = MockMvcBuilders
                .standaloneSetup(new CompanySettingsController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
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
    void allAuthenticatedRolesCanReadCompanyDefaultLanguageAndDirection()
            throws Exception {

        for (Role role : Role.values()) {
            Language language = Language.values()[role.ordinal()];
            when(regionalSettingsRepository.findById((short) 1))
                    .thenReturn(Optional.of(
                            new RegionalSettings((short) 1, language)
                    ));
            clearInvocations(regionalSettingsRepository);

            mockMvc.perform(get(ENDPOINT)
                            .header(AUTHORIZATION, BEARER + tokenFor(role))
                            .header("X-User-Id", "999")
                            .param("id", "999")
                            .param("userId", "999"))
                    .andExpect(status().isOk())
                    .andExpect(content().json(
                            "{\"language\":\"" + language.name()
                                    + "\",\"direction\":\""
                                    + language.getDirection() + "\"}",
                            JsonCompareMode.STRICT
                    ));

            verify(regionalSettingsRepository).findById((short) 1);
            verify(regionalSettingsRepository, never())
                    .updateLanguage(anyString());
        }
    }

    @Test
    void adminCanUpdateAllSupportedLanguagesWithDerivedDirections()
            throws Exception {

        AtomicReference<Language> stored =
                new AtomicReference<>(Language.EN);
        when(regionalSettingsRepository.findById((short) 1))
                .thenAnswer(invocation -> Optional.of(
                        new RegionalSettings((short) 1, stored.get())
                ));
        when(regionalSettingsRepository.findByIdForUpdate((short) 1))
                .thenAnswer(invocation -> Optional.of(
                        new RegionalSettings((short) 1, stored.get())
                ));
        when(regionalSettingsRepository.updateLanguage(anyString()))
                .thenAnswer(invocation -> {
                    stored.set(Language.valueOf(
                            invocation.getArgument(0, String.class)
                    ));
                    return 1;
                });
        clearInvocations(regionalSettingsRepository);

        String adminToken = tokenFor(Role.ADMIN);

        for (Language language : Language.values()) {
            mockMvc.perform(put(ENDPOINT)
                            .header(AUTHORIZATION, BEARER + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "language": "%s",
                                      "id": 999,
                                      "userId": 999,
                                      "rowId": 999,
                                      "role": "VIEWER",
                                      "direction": "ltr"
                                    }
                                    """.formatted(language.name())))
                    .andExpect(status().isOk())
                    .andExpect(content().json(
                            "{\"language\":\"" + language.name()
                                    + "\",\"direction\":\""
                                    + language.getDirection() + "\"}",
                            JsonCompareMode.STRICT
                    ));

            assertThat(stored.get()).isEqualTo(language);

            mockMvc.perform(get(ENDPOINT)
                            .header(AUTHORIZATION, BEARER + adminToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.language").value(language.name()))
                    .andExpect(jsonPath("$.direction")
                            .value(language.getDirection()));
        }

        ArgumentCaptor<String> languageCaptor =
                ArgumentCaptor.forClass(String.class);
        verify(regionalSettingsRepository, times(Language.values().length))
                .updateLanguage(languageCaptor.capture());
        assertThat(languageCaptor.getAllValues())
                .containsExactly("EN", "TR", "FR", "AR");
    }

    @Test
    void nonAdminRolesAndUnauthenticatedRequestsCannotUpdate()
            throws Exception {

        String validBody = "{\"language\":\"TR\"}";

        for (Role role : List.of(
                Role.MANAGER,
                Role.STOCK_KEEPER,
                Role.VIEWER
        )) {
            mockMvc.perform(put(ENDPOINT)
                            .header(AUTHORIZATION, BEARER + tokenFor(role))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(validBody))
                    .andExpect(status().isForbidden())
                    .andExpect(content().json(
                            FORBIDDEN_BODY,
                            JsonCompareMode.STRICT
                    ));
        }

        mockMvc.perform(get(ENDPOINT))
                .andExpect(status().isUnauthorized())
                .andExpect(content().json(
                        UNAUTHORIZED_BODY,
                        JsonCompareMode.STRICT
                ));
        mockMvc.perform(put(ENDPOINT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isUnauthorized())
                .andExpect(content().json(
                        UNAUTHORIZED_BODY,
                        JsonCompareMode.STRICT
                ));

        String invalidToken = JwtTestSupport.sign(
                JWSAlgorithm.HS256,
                JwtTestSupport.differentSecret(),
                JwtTestSupport.validClaims()
        );
        mockMvc.perform(get(ENDPOINT)
                        .header(AUTHORIZATION, BEARER + invalidToken))
                .andExpect(status().isUnauthorized())
                .andExpect(content().json(
                        UNAUTHORIZED_BODY,
                        JsonCompareMode.STRICT
                ));
        mockMvc.perform(put(ENDPOINT)
                        .header(AUTHORIZATION, BEARER + invalidToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isUnauthorized())
                .andExpect(content().json(
                        UNAUTHORIZED_BODY,
                        JsonCompareMode.STRICT
                ));

        verifyNoInteractions(regionalSettingsRepository);
    }

    @Test
    void invalidLanguageIsRejectedWithSafe400WithoutRepositoryInteraction()
            throws Exception {

        String adminToken = tokenFor(Role.ADMIN);
        List<String> invalidBodies = List.of(
                "{\"language\":\"DE\"}",
                "{\"language\":\"en\"}",
                "{\"language\":\"En\"}",
                "{\"language\":\" EN \"}",
                "{}",
                "{\"language\":null}",
                "{\"language\":\"\"}",
                "{\"language\":123}",
                "{\"language\":1.5}",
                "{\"language\":true}",
                "{\"language\":false}",
                "{\"language\":[]}",
                "{\"language\":{}}",
                "not-json"
        );

        for (String body : invalidBodies) {
            MvcResult result = mockMvc.perform(put(ENDPOINT)
                            .header(AUTHORIZATION, BEARER + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.status").value(400))
                    .andReturn();

            assertThat(result.getResponse().getContentAsString())
                    .doesNotContain("Exception", "at com.ayman", "DE");
        }

        verifyNoInteractions(regionalSettingsRepository);
    }

    @Test
    void numericAndStringifiedNumericLanguagesAreRejectedWithSafe400WithoutRepositoryInteraction()
            throws Exception {

        String adminToken = tokenFor(Role.ADMIN);
        List<String> numericBodies = List.of(
                "{\"language\":0}",
                "{\"language\":1}",
                "{\"language\":2}",
                "{\"language\":3}",
                "{\"language\":\"0\"}",
                "{\"language\":\"1\"}",
                "{\"language\":\"2\"}",
                "{\"language\":\"3\"}"
        );

        for (String body : numericBodies) {
            mockMvc.perform(put(ENDPOINT)
                            .header(AUTHORIZATION, BEARER + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(content().json(
                            "{\"status\":400,\"message\":\"Invalid request\"}",
                            JsonCompareMode.STRICT
                    ));
        }

        verifyNoInteractions(regionalSettingsRepository);
    }

    @Test
    void missingSingletonRowReturnsControlled500ForReadAndUpdate()
            throws Exception {

        when(regionalSettingsRepository.findById((short) 1))
                .thenReturn(Optional.empty());
        when(regionalSettingsRepository.findByIdForUpdate((short) 1))
                .thenReturn(Optional.empty());
        clearInvocations(regionalSettingsRepository);

        mockMvc.perform(get(ENDPOINT)
                        .header(AUTHORIZATION, BEARER + tokenFor(Role.VIEWER)))
                .andExpect(status().isInternalServerError())
                .andExpect(content().json(
                        SERVER_ERROR_BODY,
                        JsonCompareMode.STRICT
                ));

        mockMvc.perform(put(ENDPOINT)
                        .header(AUTHORIZATION, BEARER + tokenFor(Role.ADMIN))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"language\":\"TR\"}"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().json(
                        SERVER_ERROR_BODY,
                        JsonCompareMode.STRICT
                ));

        verify(regionalSettingsRepository, times(1)).findById((short) 1);
        verify(regionalSettingsRepository, times(1))
                .findByIdForUpdate((short) 1);
        verify(regionalSettingsRepository, never()).updateLanguage(anyString());
    }

    @Test
    void personalSettingsPathsRemainProtectedAfterAddingCompanyMatchers()
            throws Exception {

        mockMvc.perform(get("/api/settings/personal"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().json(
                        UNAUTHORIZED_BODY,
                        JsonCompareMode.STRICT
                ));

        mockMvc.perform(get("/api/settings/personal/77")
                        .header(AUTHORIZATION, BEARER + tokenFor(Role.ADMIN)))
                .andExpect(status().isForbidden())
                .andExpect(content().json(
                        FORBIDDEN_BODY,
                        JsonCompareMode.STRICT
                ));

        verifyNoInteractions(regionalSettingsRepository);
    }

    private static String tokenFor(Role role) {
        Instant now = Instant.now();
        Map<String, Object> claims = JwtTestSupport.baseClaims(
                now.minusSeconds(60),
                now.plusSeconds(1800)
        );
        claims.put("sub", "42");
        claims.put("username", "alice.admin");
        claims.put("role", role.name());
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
            return new AppCorsProperties("http://localhost:5173");
        }
    }
}
