package com.ayman.inventorymanagementsystem.controller;

import com.ayman.inventorymanagementsystem.CapturedLogs;
import com.ayman.inventorymanagementsystem.config.AppCorsProperties;
import com.ayman.inventorymanagementsystem.config.AppJwtProperties;
import com.ayman.inventorymanagementsystem.config.SecurityConfiguration;
import com.ayman.inventorymanagementsystem.entity.AppUser;
import com.ayman.inventorymanagementsystem.entity.DateDisplayFormat;
import com.ayman.inventorymanagementsystem.entity.Language;
import com.ayman.inventorymanagementsystem.entity.NumberDisplayFormat;
import com.ayman.inventorymanagementsystem.entity.Role;
import com.ayman.inventorymanagementsystem.entity.UserPreference;
import com.ayman.inventorymanagementsystem.repository.UserPreferenceRepository;
import com.ayman.inventorymanagementsystem.repository.UserRepository;
import com.ayman.inventorymanagementsystem.security.JwtTestSupport;
import com.ayman.inventorymanagementsystem.service.PersonalSettingsService;
import com.nimbusds.jose.JWSAlgorithm;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Exercises the real Spring Security filter chain, controller, service, DTO
 * validation, and exception handling against mocked repositories.
 *
 * <p>These tests do not use a database. Concurrency tests below use in-memory
 * maps behind Mockito stubs and therefore do not prove PostgreSQL
 * {@code ON CONFLICT} atomicity, row-lock contention, or transaction isolation.
 * Real PostgreSQL integration coverage remains deferred until a separately
 * approved DBA/disposable-database phase.</p>
 */
class PersonalSettingsSecurityIntegrationTest {

    private static final String AUTHORIZATION = "Authorization";
    private static final String BEARER = "Bearer ";
    private static final String RAW_PASSWORD = "StrongPass!123";
    private static final String NEW_PASSWORD = "NewStrongPass!456";
    private static final String BOOTSTRAP_KEY = "bootstrap-marker-secret-value";
    private static final LocalDateTime CREATED_AT =
            LocalDateTime.parse("2026-12-20T10:00:00");

    private AnnotationConfigWebApplicationContext context;
    private MockMvc mockMvc;
    private UserRepository userRepository;
    private UserPreferenceRepository preferenceRepository;
    private BCryptPasswordEncoder passwordEncoder;

    @BeforeEach
    void setUp() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.register(TestBeans.class, SecurityConfiguration.class);
        context.refresh();

        FilterChainProxy securityFilterChain =
                context.getBean(FilterChainProxy.class);
        userRepository = mock(UserRepository.class);
        preferenceRepository = mock(UserPreferenceRepository.class);
        passwordEncoder = new BCryptPasswordEncoder(4);
        PersonalSettingsService service = new PersonalSettingsService(
                userRepository,
                preferenceRepository,
                passwordEncoder
        );

        mockMvc = MockMvcBuilders
                .standaloneSetup(new PersonalSettingsController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(
                        new AuthenticationPrincipalArgumentResolver()
                )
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
    void allRolesCanUseOwnPersonalEndpointsAndOnlyOwnDataChanges()
            throws Exception {

        Map<Long, AppUser> users = new ConcurrentHashMap<>();
        Map<Long, UserPreference> preferences = new ConcurrentHashMap<>();
        stubThreadSafeRepositories(users, preferences);

        long id = 11L;
        for (Role role : EnumSet.allOf(Role.class)) {
            AppUser user = user(id, "user" + id, role, true);
            users.put(id, user);
            String token = tokenFor(user);

            mockMvc.perform(get("/api/settings/personal")
                            .header(AUTHORIZATION, BEARER + token)
                            .header("X-User-Id", "999")
                            .param("userId", "999"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(id))
                    .andExpect(jsonPath("$.username").value("user" + id))
                    .andExpect(jsonPath("$.role").value(role.name()))
                    .andExpect(jsonPath("$.email").value(user.getEmail()));

            mockMvc.perform(put("/api/settings/personal/profile")
                            .header(AUTHORIZATION, BEARER + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "fullName": "Updated %d",
                                      "email": "updated.%d@example.com",
                                      "userId": 999,
                                      "id": 999,
                                      "username": "attacker",
                                      "role": "ADMIN",
                                      "enabled": false,
                                      "passwordHash": "forged",
                                      "bootstrapKey": "forged"
                                    }
                                    """.formatted(id, id)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(id))
                    .andExpect(jsonPath("$.username").value("user" + id))
                    .andExpect(jsonPath("$.fullName").value("Updated " + id))
                    .andExpect(jsonPath("$.email").value(
                            "updated." + id + "@example.com"
                    ))
                    .andExpect(jsonPath("$.role").value(role.name()))
                    .andExpect(jsonPath("$.enabled").value(true));

            AppUser updated = users.get(id);
            assertThat(updated.getUsername()).isEqualTo("user" + id);
            assertThat(updated.getRole()).isEqualTo(role);
            assertThat(updated.getEnabled()).isTrue();
            assertThat(updated.getPasswordHash()).isNotBlank();
            assertThat(passwordEncoder.matches(
                    RAW_PASSWORD,
                    updated.getPasswordHash()
            )).isTrue();
            assertThat(updated.getBootstrapKey()).isEqualTo(BOOTSTRAP_KEY);

            mockMvc.perform(get("/api/settings/personal/regional")
                            .header(AUTHORIZATION, BEARER + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.language").value(nullValue()))
                    .andExpect(jsonPath("$.timeZone").value(nullValue()))
                    .andExpect(jsonPath("$.dateFormat").value(nullValue()))
                    .andExpect(jsonPath("$.numberFormat").value(nullValue()));

            boolean french = id % 2 == 0;
            String language = french ? "FR" : "EN";
            String timeZone = french ? "Africa/Casablanca" : "Europe/Paris";
            String dateFormat = french ? "DMY_SLASH" : "ISO";
            String numberFormat = french ? "SPACE_COMMA" : "COMMA_DOT";

            mockMvc.perform(put("/api/settings/personal/regional")
                            .header(AUTHORIZATION, BEARER + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "language": "%s",
                                      "timeZone": "%s",
                                      "dateFormat": "%s",
                                      "numberFormat": "%s",
                                      "userId": 999,
                                      "id": 999,
                                      "username": "attacker",
                                      "role": "ADMIN",
                                      "enabled": false,
                                      "passwordHash": "forged",
                                      "bootstrapKey": "forged"
                                    }
                                    """.formatted(
                                    language,
                                    timeZone,
                                    dateFormat,
                                    numberFormat
                            )))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.language").value(language))
                    .andExpect(jsonPath("$.timeZone").value(timeZone))
                    .andExpect(jsonPath("$.dateFormat").value(dateFormat))
                    .andExpect(jsonPath("$.numberFormat").value(numberFormat));

            UserPreference stored = preferences.get(id);
            assertThat(stored).isNotNull();
            assertThat(stored.getUserId()).isEqualTo(id);
            assertThat(stored.getLanguage().name()).isEqualTo(language);
            assertThat(stored.getTimeZone()).isEqualTo(timeZone);
            assertThat(stored.getDateFormat().name()).isEqualTo(dateFormat);
            assertThat(stored.getNumberFormat().name()).isEqualTo(numberFormat);
            id++;
        }

        assertThat(users).hasSize(4);
        assertThat(preferences).hasSize(4);
        assertThat(preferences.keySet()).containsExactlyInAnyOrder(
                11L,
                12L,
                13L,
                14L
        );
    }

    @Test
    void crossUserAttemptsAndForgedIdentityFieldsNeverReachAnotherUser()
            throws Exception {

        AppUser alice = user(42L, "alice.admin", Role.MANAGER, true);
        AppUser bob = user(77L, "bob.viewer", Role.VIEWER, true);
        Map<Long, AppUser> users = new ConcurrentHashMap<>();
        users.put(42L, alice);
        users.put(77L, bob);
        Map<Long, UserPreference> preferences = new ConcurrentHashMap<>();
        UserPreference bobPreference = new UserPreference(
                77L,
                Language.FR,
                "Europe/Paris",
                DateDisplayFormat.DMY_SLASH,
                NumberDisplayFormat.SPACE_COMMA,
                LocalDateTime.parse("2026-12-20T08:00:00")
        );
        preferences.put(77L, bobPreference);
        stubThreadSafeRepositories(users, preferences);

        String aliceToken = tokenFor(alice);

        mockMvc.perform(get("/api/settings/personal")
                        .header(AUTHORIZATION, BEARER + aliceToken)
                        .header("X-User-Id", "77")
                        .param("userId", "77")
                        .param("id", "77")
                        .param("username", "bob.viewer"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(42))
                .andExpect(jsonPath("$.username").value("alice.admin"));

        mockMvc.perform(put("/api/settings/personal/profile")
                        .header(AUTHORIZATION, BEARER + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Alice Updated",
                                  "email": "alice.updated@example.com",
                                  "userId": 77,
                                  "id": 77,
                                  "username": "bob.viewer",
                                  "role": "ADMIN",
                                  "enabled": false,
                                  "passwordHash": "forged-hash",
                                  "bootstrapKey": "forged-key"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(42))
                .andExpect(jsonPath("$.username").value("alice.admin"))
                .andExpect(jsonPath("$.role").value("MANAGER"))
                .andExpect(jsonPath("$.enabled").value(true));

        assertThat(bob.getUsername()).isEqualTo("bob.viewer");
        assertThat(bob.getEmail()).isEqualTo("bob.viewer@example.com");
        assertThat(bob.getFullName()).isEqualTo("User 77");
        assertThat(bob.getRole()).isEqualTo(Role.VIEWER);
        assertThat(bob.getEnabled()).isTrue();
        assertThat(bob.getPasswordHash()).isNotEqualTo("forged-hash");
        assertThat(bob.getBootstrapKey()).isEqualTo(BOOTSTRAP_KEY);
        assertThat(alice.getUsername()).isEqualTo("alice.admin");
        assertThat(alice.getRole()).isEqualTo(Role.MANAGER);
        assertThat(alice.getEnabled()).isTrue();

        mockMvc.perform(put("/api/settings/personal/regional")
                        .header(AUTHORIZATION, BEARER + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "language": "FR",
                                  "timeZone": "Africa/Casablanca",
                                  "dateFormat": "ISO",
                                  "numberFormat": "DOT_COMMA",
                                  "userId": 77,
                                  "id": 77,
                                  "username": "bob.viewer",
                                  "role": "ADMIN",
                                  "enabled": false,
                                  "passwordHash": "forged-hash",
                                  "bootstrapKey": "forged-key"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.language").value("FR"))
                .andExpect(jsonPath("$.timeZone").value("Africa/Casablanca"));

        assertThat(preferences).containsOnlyKeys(42L, 77L);
        assertThat(preferences.get(42L).getTimeZone())
                .isEqualTo("Africa/Casablanca");
        UserPreference bobAfter = preferences.get(77L);
        assertThat(bobAfter.getLanguage()).isEqualTo(Language.FR);
        assertThat(bobAfter.getTimeZone()).isEqualTo("Europe/Paris");
        assertThat(bobAfter.getDateFormat())
                .isEqualTo(DateDisplayFormat.DMY_SLASH);
        assertThat(bobAfter.getNumberFormat())
                .isEqualTo(NumberDisplayFormat.SPACE_COMMA);
        assertThat(bobAfter.getUpdatedAt())
                .isEqualTo(LocalDateTime.parse("2026-12-20T08:00:00"));

        mockMvc.perform(get("/api/settings/personal/77")
                        .header(AUTHORIZATION, BEARER + aliceToken))
                .andExpect(status().isForbidden())
                .andExpect(content().json(
                        "{\"status\":403,\"message\":\"Forbidden\"}",
                        JsonCompareMode.STRICT
                ));

        verify(userRepository, never()).findById(77L);
        verify(userRepository, never()).findByIdForUpdate(77L);
        verify(preferenceRepository, never()).findForUser(77L);
        verify(preferenceRepository, never()).upsertForUser(
                eq(77L),
                nullable(String.class),
                nullable(String.class),
                nullable(String.class),
                nullable(String.class),
                any(LocalDateTime.class)
        );
    }

    @Test
    void forgedSensitiveFieldsCannotChangePasswordRoleEnabledOrBootstrapState()
            throws Exception {

        AppUser alice = user(42L, "alice.admin", Role.MANAGER, true);
        AppUser bob = user(77L, "bob.viewer", Role.VIEWER, true);
        String aliceOriginalHash = alice.getPasswordHash();
        String bobOriginalHash = bob.getPasswordHash();
        Map<Long, AppUser> users = new ConcurrentHashMap<>();
        users.put(42L, alice);
        users.put(77L, bob);
        Map<Long, UserPreference> preferences = new ConcurrentHashMap<>();
        stubThreadSafeRepositories(users, preferences);

        try (CapturedLogs logs = new CapturedLogs()) {
            MvcResult result = mockMvc.perform(
                            put("/api/settings/personal/password")
                                    .header(
                                            AUTHORIZATION,
                                            BEARER + tokenFor(alice)
                                    )
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("""
                                            {
                                              "currentPassword": "StrongPass!123",
                                              "newPassword": "NewStrongPass!456",
                                              "userId": 77,
                                              "id": 77,
                                              "username": "attacker",
                                              "role": "ADMIN",
                                              "enabled": false,
                                              "passwordHash": "forged-hash",
                                              "bootstrapKey": "forged-key"
                                            }
                                            """))
                    .andExpect(status().isNoContent())
                    .andReturn();

            assertThat(result.getResponse().getContentAsString()).isEmpty();
            assertThat(alice.getPasswordHash()).isNotEqualTo(aliceOriginalHash);
            assertThat(passwordEncoder.matches(
                    NEW_PASSWORD,
                    alice.getPasswordHash()
            )).isTrue();
            assertThat(alice.getUsername()).isEqualTo("alice.admin");
            assertThat(alice.getRole()).isEqualTo(Role.MANAGER);
            assertThat(alice.getEnabled()).isTrue();
            assertThat(alice.getBootstrapKey()).isEqualTo(BOOTSTRAP_KEY);
            assertThat(bob.getPasswordHash()).isEqualTo(bobOriginalHash);
            assertThat(bob.getRole()).isEqualTo(Role.VIEWER);
            assertThat(bob.getEnabled()).isTrue();

            assertThat(logs.messages()).doesNotContain(
                    RAW_PASSWORD,
                    NEW_PASSWORD,
                    aliceOriginalHash,
                    alice.getPasswordHash(),
                    bobOriginalHash,
                    BOOTSTRAP_KEY,
                    "forged-hash",
                    "forged-key"
            );

            verify(userRepository, never()).findByIdForUpdate(77L);
            verify(userRepository, never()).saveAndFlush(bob);
        }
    }

    @Test
    void unauthenticatedAndInvalidTokensAreRejectedBeforeAnyPersonalLogic()
            throws Exception {

        mockMvc.perform(get("/api/settings/personal"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().json(
                        "{\"status\":401,\"message\":\"Unauthorized\"}",
                        JsonCompareMode.STRICT
                ));

        String invalidToken = JwtTestSupport.sign(
                JWSAlgorithm.HS256,
                JwtTestSupport.differentSecret(),
                JwtTestSupport.validClaims()
        );
        mockMvc.perform(get("/api/settings/personal/regional")
                        .header(AUTHORIZATION, BEARER + invalidToken))
                .andExpect(status().isUnauthorized())
                .andExpect(content().json(
                        "{\"status\":401,\"message\":\"Unauthorized\"}",
                        JsonCompareMode.STRICT
                ));

        verifyNoInteractions(userRepository, preferenceRepository);
    }

    @Test
    void paddedProfileAndRegionalInputsAreNormalizedBeforeValidation()
            throws Exception {

        AppUser alice = user(42L, "alice.admin", Role.MANAGER, true);
        Map<Long, AppUser> users = new ConcurrentHashMap<>();
        users.put(42L, alice);
        Map<Long, UserPreference> preferences = new ConcurrentHashMap<>();
        stubThreadSafeRepositories(users, preferences);
        String token = tokenFor(alice);

        String maxLengthName = "N".repeat(160);
        mockMvc.perform(put("/api/settings/personal/profile")
                        .header(AUTHORIZATION, BEARER + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "  %s  ",
                                  "email": "  Padded.Email@Example.COM  "
                                }
                                """.formatted(maxLengthName)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value(maxLengthName))
                .andExpect(jsonPath("$.email").value(
                        "padded.email@example.com"
                ));

        assertThat(alice.getFullName()).isEqualTo(maxLengthName);
        assertThat(alice.getEmail()).isEqualTo("padded.email@example.com");

        mockMvc.perform(put("/api/settings/personal/regional")
                        .header(AUTHORIZATION, BEARER + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "language": "FR",
                                  "timeZone": "  Africa/Casablanca  ",
                                  "dateFormat": "DMY_SLASH",
                                  "numberFormat": "SPACE_COMMA"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.timeZone").value("Africa/Casablanca"));

        assertThat(preferences.get(42L).getTimeZone())
                .isEqualTo("Africa/Casablanca");

        mockMvc.perform(put("/api/settings/personal/profile")
                        .header(AUTHORIZATION, BEARER + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "  %s  ",
                                  "email": "valid@example.com"
                                }
                                """.formatted("A".repeat(161))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.errors.fullName").value(
                        "Full name is too long"
                ));

        mockMvc.perform(put("/api/settings/personal/regional")
                        .header(AUTHORIZATION, BEARER + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "timeZone": "  %s  "
                                }
                                """.formatted("A".repeat(65))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.errors.timeZone").value(
                        "Time zone is too long"
                ));
    }

    @Test
    void wrongCurrentPasswordReturnsSafe400WithoutChangingHash()
            throws Exception {

        AppUser alice = user(42L, "alice.admin", Role.MANAGER, true);
        String originalHash = alice.getPasswordHash();
        Map<Long, AppUser> users = new ConcurrentHashMap<>();
        users.put(42L, alice);
        Map<Long, UserPreference> preferences = new ConcurrentHashMap<>();
        stubThreadSafeRepositories(users, preferences);
        String wrongPassword = "WrongPass!123";

        try (CapturedLogs logs = new CapturedLogs()) {
            MvcResult result = mockMvc.perform(
                            put("/api/settings/personal/password")
                                    .header(
                                            AUTHORIZATION,
                                            BEARER + tokenFor(alice)
                                    )
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("""
                                            {
                                              "currentPassword": "%s",
                                              "newPassword": "%s",
                                              "userId": 77,
                                              "passwordHash": "forged-hash",
                                              "bootstrapKey": "forged-key"
                                            }
                                            """.formatted(
                                            wrongPassword,
                                            NEW_PASSWORD
                                    )))
                    .andExpect(status().isBadRequest())
                    .andExpect(content().json(
                            "{\"status\":400,"
                                    + "\"message\":"
                                    + "\"Current password is incorrect\"}",
                            JsonCompareMode.STRICT
                    ))
                    .andReturn();

            assertThat(result.getResponse().getContentAsString())
                    .doesNotContain(
                            wrongPassword,
                            RAW_PASSWORD,
                            NEW_PASSWORD,
                            originalHash,
                            BOOTSTRAP_KEY,
                            "forged-hash",
                            "forged-key"
                    );
            assertThat(alice.getPasswordHash()).isEqualTo(originalHash);
            assertThat(passwordEncoder.matches(
                    RAW_PASSWORD,
                    alice.getPasswordHash()
            )).isTrue();
            assertThat(logs.messages()).doesNotContain(
                    wrongPassword,
                    RAW_PASSWORD,
                    NEW_PASSWORD,
                    originalHash,
                    BOOTSTRAP_KEY,
                    "forged-hash",
                    "forged-key"
            );

            verify(userRepository, never()).saveAndFlush(any(AppUser.class));
        }
    }

    @Test
    void invalidNewPasswordReturnsSafe400WithoutChangingHash()
            throws Exception {

        AppUser alice = user(42L, "alice.admin", Role.MANAGER, true);
        String originalHash = alice.getPasswordHash();
        Map<Long, AppUser> users = new ConcurrentHashMap<>();
        users.put(42L, alice);
        Map<Long, UserPreference> preferences = new ConcurrentHashMap<>();
        stubThreadSafeRepositories(users, preferences);
        String tooShort = "Short!1";
        String tooLong = "X".repeat(73);

        try (CapturedLogs logs = new CapturedLogs()) {
            for (String invalidNewPassword : List.of(tooShort, tooLong)) {
                MvcResult result = mockMvc.perform(
                                put("/api/settings/personal/password")
                                        .header(
                                                AUTHORIZATION,
                                                BEARER + tokenFor(alice)
                                        )
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content("""
                                                {
                                                  "currentPassword": "%s",
                                                  "newPassword": "%s",
                                                  "userId": 77,
                                                  "passwordHash": "forged-hash",
                                                  "bootstrapKey": "forged-key"
                                                }
                                                """.formatted(
                                                RAW_PASSWORD,
                                                invalidNewPassword
                                        )))
                        .andExpect(status().isBadRequest())
                        .andExpect(content().json(
                                "{\"status\":400,\"message\":"
                                        + "\"Password must be between 8 and "
                                        + "72 UTF-8 bytes\"}",
                                JsonCompareMode.STRICT
                        ))
                        .andReturn();

                assertThat(result.getResponse().getContentAsString())
                        .doesNotContain(
                                RAW_PASSWORD,
                                invalidNewPassword,
                                originalHash,
                                BOOTSTRAP_KEY,
                                "forged-hash",
                                "forged-key"
                        );
            }

            assertThat(alice.getPasswordHash()).isEqualTo(originalHash);
            assertThat(passwordEncoder.matches(
                    RAW_PASSWORD,
                    alice.getPasswordHash()
            )).isTrue();
            assertThat(logs.messages()).doesNotContain(
                    RAW_PASSWORD,
                    tooShort,
                    tooLong,
                    originalHash,
                    BOOTSTRAP_KEY,
                    "forged-hash",
                    "forged-key"
            );

            verify(userRepository, never()).saveAndFlush(any(AppUser.class));
        }
    }

    @Test
    void disabledAccountReturns401ForAllPersonalEndpoints() throws Exception {
        AppUser disabled = user(42L, "alice.disabled", Role.MANAGER, false);
        String originalHash = disabled.getPasswordHash();
        Map<Long, AppUser> users = new ConcurrentHashMap<>();
        users.put(42L, disabled);
        Map<Long, UserPreference> preferences = new ConcurrentHashMap<>();
        stubThreadSafeRepositories(users, preferences);

        try (CapturedLogs logs = new CapturedLogs()) {
            assertAllPersonalEndpointsReturn401(tokenFor(disabled));

            assertThat(logs.messages()).doesNotContain(
                    RAW_PASSWORD,
                    NEW_PASSWORD,
                    originalHash,
                    BOOTSTRAP_KEY
            );
        }

        assertThat(preferences).isEmpty();
        assertThat(disabled.getPasswordHash()).isEqualTo(originalHash);
        verify(userRepository, never()).saveAndFlush(any(AppUser.class));
        verify(preferenceRepository, never()).upsertForUser(
                anyLong(),
                nullable(String.class),
                nullable(String.class),
                nullable(String.class),
                nullable(String.class),
                any(LocalDateTime.class)
        );
    }

    @Test
    void missingAccountReturns401ForAllPersonalEndpoints() throws Exception {
        AppUser missing = user(42L, "alice.missing", Role.MANAGER, true);
        String originalHash = missing.getPasswordHash();
        Map<Long, AppUser> users = new ConcurrentHashMap<>();
        Map<Long, UserPreference> preferences = new ConcurrentHashMap<>();
        stubThreadSafeRepositories(users, preferences);

        try (CapturedLogs logs = new CapturedLogs()) {
            assertAllPersonalEndpointsReturn401(tokenFor(missing));

            assertThat(logs.messages()).doesNotContain(
                    RAW_PASSWORD,
                    NEW_PASSWORD,
                    originalHash,
                    BOOTSTRAP_KEY
            );
        }

        assertThat(preferences).isEmpty();
        verify(userRepository, never()).saveAndFlush(any(AppUser.class));
        verify(preferenceRepository, never()).upsertForUser(
                anyLong(),
                nullable(String.class),
                nullable(String.class),
                nullable(String.class),
                nullable(String.class),
                any(LocalDateTime.class)
        );
    }

    @Test
    void duplicateEmailConflictReturnsSafe409WithoutMutatingProfile()
            throws Exception {

        AppUser alice = user(42L, "alice.admin", Role.MANAGER, true);
        String originalEmail = alice.getEmail();
        String originalFullName = alice.getFullName();
        String originalHash = alice.getPasswordHash();
        Map<Long, AppUser> users = new ConcurrentHashMap<>();
        users.put(42L, alice);
        Map<Long, UserPreference> preferences = new ConcurrentHashMap<>();
        stubThreadSafeRepositories(users, preferences);
        when(userRepository.existsByEmail("taken@example.com"))
                .thenReturn(true);

        try (CapturedLogs logs = new CapturedLogs()) {
            MvcResult result = mockMvc.perform(
                            put("/api/settings/personal/profile")
                                    .header(
                                            AUTHORIZATION,
                                            BEARER + tokenFor(alice)
                                    )
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("""
                                            {
                                              "fullName": "Changed Name",
                                              "email": "  taken@example.com  ",
                                              "userId": 77,
                                              "role": "ADMIN",
                                              "passwordHash": "forged-hash",
                                              "bootstrapKey": "forged-key"
                                            }
                                            """))
                    .andExpect(status().isConflict())
                    .andExpect(content().json(
                            "{\"status\":409,"
                                    + "\"message\":\"Email already exists\"}",
                            JsonCompareMode.STRICT
                    ))
                    .andReturn();

            assertThat(result.getResponse().getContentAsString())
                    .doesNotContain(
                            originalHash,
                            BOOTSTRAP_KEY,
                            "forged-hash",
                            "forged-key",
                            "taken@example.com"
                    );
            assertThat(alice.getEmail()).isEqualTo(originalEmail);
            assertThat(alice.getFullName()).isEqualTo(originalFullName);
            assertThat(alice.getPasswordHash()).isEqualTo(originalHash);
            assertThat(logs.messages()).doesNotContain(
                    originalHash,
                    BOOTSTRAP_KEY,
                    "forged-hash",
                    "forged-key"
            );

            verify(userRepository, never()).saveAndFlush(any(AppUser.class));
        }
    }

    /**
     * Runs against mocked repositories and an in-memory map. It demonstrates
     * principal-based isolation at the service/security layer only; it does not
     * establish PostgreSQL transaction isolation or row-lock behavior.
     */
    @Test
    void concurrentRegionalUpdatesForDifferentUsersRemainIsolated()
            throws Exception {

        Map<Long, AppUser> users = new ConcurrentHashMap<>();
        Map<Long, UserPreference> preferences = new ConcurrentHashMap<>();
        stubThreadSafeRepositories(users, preferences);

        Set<Role> roles = EnumSet.allOf(Role.class);
        List<Long> userIds = new ArrayList<>();
        long id = 201L;
        for (Role role : roles) {
            AppUser user = user(id, "user" + id, role, true);
            users.put(id, user);
            userIds.add(id);
            id++;
        }

        ExecutorService executor = Executors.newFixedThreadPool(userIds.size());
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();
        try {
            for (int index = 0; index < userIds.size(); index++) {
                Long userId = userIds.get(index);
                AppUser user = users.get(userId);
                boolean french = index % 2 == 0;
                String language = french ? "FR" : "EN";
                String timeZone = french ? "Africa/Casablanca" : "Europe/Paris";
                String dateFormat = french ? "DMY_SLASH" : "ISO";
                String numberFormat = french ? "SPACE_COMMA" : "COMMA_DOT";
                String token = tokenFor(user);

                String body = """
                        {
                          "language": "%s",
                          "timeZone": "%s",
                          "dateFormat": "%s",
                          "numberFormat": "%s",
                          "userId": 999,
                          "id": 999
                        }
                        """.formatted(
                        language,
                        timeZone,
                        dateFormat,
                        numberFormat
                );

                futures.add(executor.submit(() -> {
                    try {
                        start.await();
                        MvcResult result = mockMvc.perform(
                                        put("/api/settings/personal/regional")
                                                .header(
                                                        AUTHORIZATION,
                                                        BEARER + token
                                                )
                                                .contentType(
                                                        MediaType.APPLICATION_JSON
                                                )
                                                .content(body)
                                )
                                .andReturn();
                        return result.getResponse().getStatus();
                    } finally {
                        SecurityContextHolder.clearContext();
                    }
                }));
            }

            start.countDown();
            for (Future<Integer> future : futures) {
                assertThat(future.get(15, TimeUnit.SECONDS)).isEqualTo(200);
            }
        } finally {
            executor.shutdownNow();
        }

        assertThat(preferences).hasSize(userIds.size());
        for (int index = 0; index < userIds.size(); index++) {
            Long userId = userIds.get(index);
            UserPreference stored = preferences.get(userId);
            boolean french = index % 2 == 0;

            assertThat(stored).isNotNull();
            assertThat(stored.getUserId()).isEqualTo(userId);
            assertThat(stored.getLanguage()).isEqualTo(
                    french ? Language.FR : Language.EN
            );
            assertThat(stored.getTimeZone()).isEqualTo(
                    french ? "Africa/Casablanca" : "Europe/Paris"
            );
            assertThat(stored.getDateFormat()).isEqualTo(
                    french ? DateDisplayFormat.DMY_SLASH
                            : DateDisplayFormat.ISO
            );
            assertThat(stored.getNumberFormat()).isEqualTo(
                    french ? NumberDisplayFormat.SPACE_COMMA
                            : NumberDisplayFormat.COMMA_DOT
            );
        }
    }

    private void assertAllPersonalEndpointsReturn401(String token)
            throws Exception {

        String expected = "{\"status\":401,\"message\":\"Unauthorized\"}";

        mockMvc.perform(get("/api/settings/personal")
                        .header(AUTHORIZATION, BEARER + token))
                .andExpect(status().isUnauthorized())
                .andExpect(content().json(expected, JsonCompareMode.STRICT));

        mockMvc.perform(put("/api/settings/personal/profile")
                        .header(AUTHORIZATION, BEARER + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Updated Name",
                                  "email": "updated@example.com"
                                }
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(content().json(expected, JsonCompareMode.STRICT));

        mockMvc.perform(put("/api/settings/personal/password")
                        .header(AUTHORIZATION, BEARER + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "currentPassword": "%s",
                                  "newPassword": "%s"
                                }
                                """.formatted(RAW_PASSWORD, NEW_PASSWORD)))
                .andExpect(status().isUnauthorized())
                .andExpect(content().json(expected, JsonCompareMode.STRICT));

        mockMvc.perform(get("/api/settings/personal/regional")
                        .header(AUTHORIZATION, BEARER + token))
                .andExpect(status().isUnauthorized())
                .andExpect(content().json(expected, JsonCompareMode.STRICT));

        mockMvc.perform(put("/api/settings/personal/regional")
                        .header(AUTHORIZATION, BEARER + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "language": "EN",
                                  "timeZone": "UTC",
                                  "dateFormat": "ISO",
                                  "numberFormat": "COMMA_DOT"
                                }
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(content().json(expected, JsonCompareMode.STRICT));
    }

    /**
     * Stubs repositories with in-memory maps to test principal routing. The
     * stub's map operation is not evidence of PostgreSQL upsert atomicity.
     */
    private void stubThreadSafeRepositories(
            Map<Long, AppUser> users,
            Map<Long, UserPreference> preferences) {

        when(userRepository.findById(anyLong()))
                .thenAnswer(invocation -> Optional.ofNullable(
                        users.get(invocation.getArgument(0, Long.class))
                ));
        when(userRepository.findByIdForUpdate(anyLong()))
                .thenAnswer(invocation -> Optional.ofNullable(
                        users.get(invocation.getArgument(0, Long.class))
                ));
        when(userRepository.existsByEmail(any(String.class)))
                .thenReturn(false);
        when(userRepository.saveAndFlush(any(AppUser.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        when(preferenceRepository.findForUser(anyLong()))
                .thenAnswer(invocation -> Optional.ofNullable(
                        preferences.get(invocation.getArgument(0, Long.class))
                ));
        when(preferenceRepository.upsertForUser(
                anyLong(),
                nullable(String.class),
                nullable(String.class),
                nullable(String.class),
                nullable(String.class),
                any(LocalDateTime.class)
        )).thenAnswer(invocation -> {
            Long userId = invocation.getArgument(0, Long.class);
            String language = invocation.getArgument(1, String.class);
            String timeZone = invocation.getArgument(2, String.class);
            String dateFormat = invocation.getArgument(3, String.class);
            String numberFormat = invocation.getArgument(4, String.class);
            LocalDateTime updatedAt = invocation.getArgument(5);

            preferences.compute(userId, (key, ignored) -> new UserPreference(
                    key,
                    language == null ? null : Language.valueOf(language),
                    timeZone,
                    dateFormat == null
                            ? null
                            : DateDisplayFormat.valueOf(dateFormat),
                    numberFormat == null
                            ? null
                            : NumberDisplayFormat.valueOf(numberFormat),
                    updatedAt
            ));
            return 1;
        });
    }

    private AppUser user(Long id, String username, Role role, boolean enabled) {
        AppUser user = new AppUser();
        user.setId(id);
        user.setUsername(username);
        user.setEmail(username + "@example.com");
        user.setPasswordHash(passwordEncoder.encode(RAW_PASSWORD));
        user.setFullName("User " + id);
        user.setRole(role);
        user.setEnabled(enabled);
        user.setCreatedAt(CREATED_AT);
        user.setBootstrapKey(BOOTSTRAP_KEY);
        return user;
    }

    private static String tokenFor(AppUser user) {
        Instant now = Instant.now();
        Map<String, Object> claims = JwtTestSupport.baseClaims(
                now.minusSeconds(60),
                now.plusSeconds(1800)
        );
        claims.put("sub", user.getId().toString());
        claims.put("username", user.getUsername());
        claims.put("role", user.getRole().name());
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
