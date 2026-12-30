package com.ayman.inventorymanagementsystem.controller;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.ayman.inventorymanagementsystem.entity.AppUser;
import com.ayman.inventorymanagementsystem.entity.DateDisplayFormat;
import com.ayman.inventorymanagementsystem.entity.Language;
import com.ayman.inventorymanagementsystem.entity.NumberDisplayFormat;
import com.ayman.inventorymanagementsystem.entity.RegionalSettings;
import com.ayman.inventorymanagementsystem.entity.Role;
import com.ayman.inventorymanagementsystem.entity.UserPreference;
import com.ayman.inventorymanagementsystem.repository.RegionalSettingsRepository;
import com.ayman.inventorymanagementsystem.repository.UserPreferenceRepository;
import com.ayman.inventorymanagementsystem.repository.UserRepository;
import com.ayman.inventorymanagementsystem.security.AuthenticatedUser;
import com.ayman.inventorymanagementsystem.security.JwtTokenService;
import com.ayman.inventorymanagementsystem.security.PasswordConfig;
import com.ayman.inventorymanagementsystem.service.AuthenticationService;
import com.ayman.inventorymanagementsystem.service.RegistrationService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthControllerAuthenticationTest {

    private static final String LOGIN_ENDPOINT = "/api/auth/login";
    private static final String CURRENT_USER_ENDPOINT = "/api/auth/me";
    private static final String RAW_PASSWORD = "LoginPass!123";
    private static final String NORMALIZED_USERNAME = "alice.admin";
    private static final String NORMALIZED_EMAIL = "alice.admin@example.com";
    private static final String EMAIL = "alice.admin@example.com";
    private static final String FULL_NAME = "Alice Admin";
    private static final String BOOTSTRAP_KEY = "bootstrap-admin";
    private static final String TOKEN = "signed-jwt-token-secret-value";
    private static final Instant EXPIRES_AT = Instant.parse("2026-12-20T12:30:00Z");

    private UserRepository userRepository;
    private BCryptPasswordEncoder passwordEncoder;
    private JwtTokenService jwtTokenService;
    private UserPreferenceRepository userPreferenceRepository;
    private RegionalSettingsRepository regionalSettingsRepository;
    private RegistrationService registrationService;
    private MockMvc mockMvc;
    private String passwordHash;
    private AppUser activeUser;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        passwordEncoder = spyEncoder();
        passwordHash = passwordEncoder.encode(RAW_PASSWORD);
        clearInvocations(passwordEncoder);

        jwtTokenService = mock(JwtTokenService.class);
        userPreferenceRepository = mock(UserPreferenceRepository.class);
        regionalSettingsRepository = mock(RegionalSettingsRepository.class);
        when(regionalSettingsRepository.findById((short) 1))
                .thenReturn(Optional.of(new RegionalSettings((short) 1, Language.EN)));
        when(userPreferenceRepository.findForUser(anyLong()))
                .thenReturn(Optional.empty());
        clearInvocations(userPreferenceRepository, regionalSettingsRepository);
        registrationService = mock(RegistrationService.class);
        AuthenticationService authenticationService = new AuthenticationService(
                userRepository,
                passwordEncoder,
                jwtTokenService,
                userPreferenceRepository,
                regionalSettingsRepository
        );
        activeUser = activeUser();

        mockMvc = MockMvcBuilders
                .standaloneSetup(new AuthController(registrationService, authenticationService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(
                        new AuthenticationPrincipalArgumentResolver()
                )
                .build();
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void loginSuccessReturnsOnlyApprovedFieldsWithoutLeakingSensitiveData()
            throws Exception {

        when(userRepository.findByUsername(NORMALIZED_USERNAME))
                .thenReturn(Optional.of(activeUser));
        when(jwtTokenService.generateToken(any(AppUser.class)))
                .thenReturn(new JwtTokenService.GeneratedToken(TOKEN, EXPIRES_AT));

        try (LogCapture logs = new LogCapture()) {
            MvcResult result = mockMvc.perform(post(LOGIN_ENDPOINT)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginJson("  Alice.Admin  ", RAW_PASSWORD)))
                    .andExpect(status().isOk())
                    .andReturn();

            String responseBody = result.getResponse().getContentAsString();
            Map<String, Object> response = readMap(responseBody);

            assertThat(response).containsOnlyKeys(
                    "accessToken",
                    "tokenType",
                    "expiresAt",
                    "user"
            );
            assertThat(response.get("accessToken")).isEqualTo(TOKEN);
            assertThat(response.get("tokenType")).isEqualTo("Bearer");
            assertThat(response.get("expiresAt")).isNotNull();

            Map<String, Object> user = readNestedMap(response, "user");
            assertThat(user).containsOnlyKeys(
                    "id",
                    "username",
                    "role",
                    "effectiveLanguage",
                    "companyDefaultLanguage",
                    "direction"
            );
            assertThat(user.get("id")).isEqualTo(42);
            assertThat(user.get("username")).isEqualTo(NORMALIZED_USERNAME);
            assertThat(user.get("role")).isEqualTo("MANAGER");
            assertThat(user.get("effectiveLanguage")).isEqualTo("EN");
            assertThat(user.get("companyDefaultLanguage")).isEqualTo("EN");
            assertThat(user.get("direction")).isEqualTo("ltr");

            assertThat(responseBody).doesNotContain(
                    RAW_PASSWORD,
                    passwordHash,
                    EMAIL,
                    FULL_NAME,
                    BOOTSTRAP_KEY
            );
            assertThat(logs.allMessages()).doesNotContain(
                    TOKEN,
                    RAW_PASSWORD,
                    passwordHash,
                    EMAIL,
                    FULL_NAME,
                    BOOTSTRAP_KEY
            );
        }

        verify(regionalSettingsRepository).findById((short) 1);
        verify(userPreferenceRepository).findForUser(42L);
    }

    @Test
    void loginFailureReturnsExactGeneric401WithoutLeakingSensitiveData()
            throws Exception {

        when(userRepository.findByUsername("missing.user"))
                .thenReturn(Optional.empty());

        try (LogCapture logs = new LogCapture()) {
            MvcResult result = mockMvc.perform(post(LOGIN_ENDPOINT)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginJson("  Missing.User  ", RAW_PASSWORD)))
                    .andExpect(status().isUnauthorized())
                    .andExpect(content().json(
                            "{\"status\":401,\"message\":\"Unauthorized\"}",
                            true))
                    .andReturn();

            String responseBody = result.getResponse().getContentAsString();
            assertThat(responseBody)
                    .doesNotContain(RAW_PASSWORD, passwordHash, TOKEN);
            assertThat(logs.allMessages())
                    .doesNotContain(RAW_PASSWORD, passwordHash, TOKEN);
        }

        verifyNoInteractions(passwordEncoder, jwtTokenService);
    }

    @Test
    void invalidPasswordReturnsGeneric401WithoutRepositoryOrEncoderInteraction()
            throws Exception {

        try (LogCapture logs = new LogCapture()) {
            MvcResult result = mockMvc.perform(post(LOGIN_ENDPOINT)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginJson(NORMALIZED_USERNAME, "short")))
                    .andExpect(status().isUnauthorized())
                    .andExpect(content().json(
                            "{\"status\":401,\"message\":\"Unauthorized\"}",
                            true))
                    .andReturn();

            String responseBody = result.getResponse().getContentAsString();
            assertThat(responseBody).doesNotContain("short", passwordHash, TOKEN);
            assertThat(logs.allMessages())
                    .doesNotContain("short", passwordHash, TOKEN);
        }

        verifyNoInteractions(userRepository, passwordEncoder, jwtTokenService);
    }

    @Test
    void currentUserReturnsOnlyPrincipalSummaryAndIgnoresClientIdentityInput()
            throws Exception {

        AuthenticatedUser principal = new AuthenticatedUser(
                77L,
                "  Manager.User  ",
                Role.STOCK_KEEPER
        );
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        principal,
                        null,
                        List.of(new SimpleGrantedAuthority("ROLE_STOCK_KEEPER"))
                )
        );

        try (LogCapture logs = new LogCapture()) {
            MvcResult result = mockMvc.perform(get(CURRENT_USER_ENDPOINT)
                            .header("X-User-Id", "999")
                            .header("X-Username", "attacker")
                            .param("id", "999")
                            .param("username", "attacker")
                            .param("role", "ADMIN"))
                    .andExpect(status().isOk())
                    .andReturn();

            String responseBody = result.getResponse().getContentAsString();
            Map<String, Object> response = readMap(responseBody);

            assertThat(response).containsOnlyKeys(
                    "id",
                    "username",
                    "role",
                    "effectiveLanguage",
                    "companyDefaultLanguage",
                    "direction"
            );
            assertThat(response.get("id")).isEqualTo(77);
            assertThat(response.get("username")).isEqualTo("manager.user");
            assertThat(response.get("role")).isEqualTo("STOCK_KEEPER");
            assertThat(response.get("effectiveLanguage")).isEqualTo("EN");
            assertThat(response.get("companyDefaultLanguage")).isEqualTo("EN");
            assertThat(response.get("direction")).isEqualTo("ltr");
            assertThat(responseBody)
                    .doesNotContain("attacker", "999", "ADMIN");
            assertThat(logs.allMessages())
                    .doesNotContain(TOKEN, RAW_PASSWORD, passwordHash);
        }

        verify(regionalSettingsRepository).findById((short) 1);
        verify(userPreferenceRepository).findForUser(77L);
        verify(userPreferenceRepository, never()).findForUser(999L);
        verifyNoInteractions(userRepository, passwordEncoder, jwtTokenService);
    }

    @Test
    void currentUserWithoutAuthenticatedPrincipalReturnsGeneric401()
            throws Exception {

        SecurityContextHolder.clearContext();

        try (LogCapture logs = new LogCapture()) {
            MvcResult result = mockMvc.perform(get(CURRENT_USER_ENDPOINT))
                    .andExpect(status().isUnauthorized())
                    .andExpect(content().json(
                            "{\"status\":401,\"message\":\"Unauthorized\"}",
                            true))
                    .andReturn();

            String responseBody = result.getResponse().getContentAsString();
            assertThat(responseBody).doesNotContain(TOKEN, RAW_PASSWORD, passwordHash);
            assertThat(logs.allMessages())
                    .doesNotContain(TOKEN, RAW_PASSWORD, passwordHash);
        }

        verifyNoInteractions(userRepository, passwordEncoder, jwtTokenService);
    }

    @Test
    void loginAndCurrentUserReturnConsistentLanguageFields() throws Exception {
        when(regionalSettingsRepository.findById((short) 1))
                .thenReturn(Optional.of(new RegionalSettings((short) 1, Language.TR)));
        when(userPreferenceRepository.findForUser(42L))
                .thenReturn(Optional.of(preference(42L, Language.AR)));
        clearInvocations(userPreferenceRepository, regionalSettingsRepository);
        when(userRepository.findByUsername(NORMALIZED_USERNAME))
                .thenReturn(Optional.of(activeUser));
        when(jwtTokenService.generateToken(any(AppUser.class)))
                .thenReturn(new JwtTokenService.GeneratedToken(TOKEN, EXPIRES_AT));

        MvcResult loginResult = mockMvc.perform(post(LOGIN_ENDPOINT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson(NORMALIZED_USERNAME, RAW_PASSWORD)))
                .andExpect(status().isOk())
                .andReturn();
        Map<String, Object> loginResponse = readMap(
                loginResult.getResponse().getContentAsString());
        Map<String, Object> loginUser = readNestedMap(loginResponse, "user");

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        new AuthenticatedUser(
                                42L,
                                NORMALIZED_USERNAME,
                                Role.MANAGER
                        ),
                        null,
                        List.of(new SimpleGrantedAuthority("ROLE_MANAGER"))
                )
        );

        MvcResult currentUserResult = mockMvc.perform(get(CURRENT_USER_ENDPOINT))
                .andExpect(status().isOk())
                .andReturn();
        Map<String, Object> currentUser = readMap(
                currentUserResult.getResponse().getContentAsString());

        assertThat(loginUser).containsOnlyKeys(
                "id",
                "username",
                "role",
                "effectiveLanguage",
                "companyDefaultLanguage",
                "direction"
        );
        assertThat(currentUser).containsOnlyKeys(
                "id",
                "username",
                "role",
                "effectiveLanguage",
                "companyDefaultLanguage",
                "direction"
        );
        assertThat(loginUser.get("id")).isEqualTo(currentUser.get("id")).isEqualTo(42);
        assertThat(loginUser.get("username"))
                .isEqualTo(currentUser.get("username"))
                .isEqualTo(NORMALIZED_USERNAME);
        assertThat(loginUser.get("role"))
                .isEqualTo(currentUser.get("role"))
                .isEqualTo("MANAGER");
        assertThat(loginUser.get("effectiveLanguage"))
                .isEqualTo(currentUser.get("effectiveLanguage"))
                .isEqualTo("AR");
        assertThat(loginUser.get("companyDefaultLanguage"))
                .isEqualTo(currentUser.get("companyDefaultLanguage"))
                .isEqualTo("TR");
        assertThat(loginUser.get("direction"))
                .isEqualTo(currentUser.get("direction"))
                .isEqualTo("rtl");
    }

    @Test
    void missingCompanyRegionalSettingsReturnsControlled500WithoutTokenOrPreferenceLookup()
            throws Exception {

        when(regionalSettingsRepository.findById((short) 1))
                .thenReturn(Optional.empty());
        clearInvocations(userPreferenceRepository, regionalSettingsRepository);
        when(userRepository.findByUsername(NORMALIZED_USERNAME))
                .thenReturn(Optional.of(activeUser));

        mockMvc.perform(post(LOGIN_ENDPOINT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson(NORMALIZED_USERNAME, RAW_PASSWORD)))
                .andExpect(status().isInternalServerError())
                .andExpect(content().json(
                        "{\"status\":500,\"message\":\"An unexpected error occurred.\"}",
                        true));

        verify(jwtTokenService, never()).generateToken(any(AppUser.class));
        verifyNoInteractions(userPreferenceRepository);
    }

    private static BCryptPasswordEncoder spyEncoder() {
        return org.mockito.Mockito.spy(new PasswordConfig().passwordEncoder());
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> readMap(String json) {
        return new ObjectMapper().readValue(json, Map.class);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> readNestedMap(
            Map<String, Object> response,
            String field) {

        return (Map<String, Object>) response.get(field);
    }

    private static UserPreference preference(Long userId, Language language) {
        return new UserPreference(
                userId,
                language,
                "UTC",
                DateDisplayFormat.ISO,
                NumberDisplayFormat.COMMA_DOT,
                LocalDateTime.of(2026, 1, 2, 3, 4, 5)
        );
    }

    private AppUser activeUser() {
        AppUser user = new AppUser();
        user.setId(42L);
        user.setUsername(NORMALIZED_USERNAME);
        user.setEmail(EMAIL);
        user.setPasswordHash(passwordHash);
        user.setFullName(FULL_NAME);
        user.setRole(Role.MANAGER);
        user.setEnabled(true);
        user.setBootstrapKey(BOOTSTRAP_KEY);
        user.setCreatedAt(LocalDateTime.of(2026, 1, 2, 3, 4, 5));
        return user;
    }

    private static String loginJson(String identifier, String password) {
        return """
                {
                  "identifier": "%s",
                  "password": "%s"
                }
                """.formatted(identifier, password);
    }

    private static final class LogCapture implements AutoCloseable {

        private final Logger logger;
        private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

        private LogCapture() {
            logger = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
            appender.start();
            logger.addAppender(appender);
        }

        private String allMessages() {
            StringBuilder messages = new StringBuilder();
            for (ILoggingEvent event : appender.list) {
                messages.append(event.getFormattedMessage()).append('\n');
                if (event.getThrowableProxy() != null
                        && event.getThrowableProxy().getMessage() != null) {
                    messages.append(event.getThrowableProxy().getMessage()).append('\n');
                }
            }
            return messages.toString();
        }

        @Override
        public void close() {
            logger.detachAppender(appender);
            appender.stop();
        }
    }
}
