package com.ayman.inventorymanagementsystem.service;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.ayman.inventorymanagementsystem.dto.LoginRequest;
import com.ayman.inventorymanagementsystem.dto.LoginResponse;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class AuthenticationServiceTest {

    private static final String RAW_PASSWORD = "LoginPass!123";
    private static final String WRONG_PASSWORD = "WrongPass!123";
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
    private AuthenticationService authenticationService;
    private String passwordHash;
    private AppUser activeUser;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        passwordEncoder = spy(new PasswordConfig().passwordEncoder());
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
        authenticationService = new AuthenticationService(
                userRepository,
                passwordEncoder,
                jwtTokenService,
                userPreferenceRepository,
                regionalSettingsRepository
        );
        activeUser = activeUser();
    }

    @Test
    void successfulUsernameLoginReturnsApprovedTokenAndSafeSummary() {
        when(userRepository.findByUsername(NORMALIZED_USERNAME))
                .thenReturn(Optional.of(activeUser));
        stubJwtSuccess();
        LoginRequest request = request("  Alice.Admin  ", RAW_PASSWORD);

        assertThat(request.toString())
                .contains("password=REDACTED")
                .doesNotContain(RAW_PASSWORD);

        try (LogCapture logs = new LogCapture()) {
            LoginResponse response = authenticationService.login(request);

            assertThat(response.accessToken()).isEqualTo(TOKEN);
            assertThat(response.tokenType()).isEqualTo("Bearer");
            assertThat(response.expiresAt()).isEqualTo(EXPIRES_AT);
            assertThat(response.user().id()).isEqualTo(42L);
            assertThat(response.user().username()).isEqualTo(NORMALIZED_USERNAME);
            assertThat(response.user().role()).isEqualTo(Role.MANAGER);
            assertThat(response.toString())
                    .contains("accessToken=REDACTED")
                    .doesNotContain(
                            TOKEN,
                            RAW_PASSWORD,
                            passwordHash,
                            EMAIL,
                            FULL_NAME,
                            BOOTSTRAP_KEY
                    );
            assertThat(logs.allMessages())
                    .doesNotContain(
                            TOKEN,
                            RAW_PASSWORD,
                            passwordHash,
                            EMAIL,
                            FULL_NAME,
                            BOOTSTRAP_KEY
                    );
        }

        verify(userRepository, times(1)).findByUsername(NORMALIZED_USERNAME);
        verify(userRepository, never()).findByEmail(anyString());
        verify(passwordEncoder, times(1)).matches(RAW_PASSWORD, passwordHash);
        verify(jwtTokenService, times(1)).generateToken(activeUser);
        verifyNoMoreInteractions(userRepository);
    }

    @Test
    void successfulEmailLoginNormalizesIdentifierBeforeLookup() {
        when(userRepository.findByEmail(NORMALIZED_EMAIL))
                .thenReturn(Optional.of(activeUser));
        stubJwtSuccess();

        try (LogCapture logs = new LogCapture()) {
            LoginResponse response = authenticationService.login(
                    request("  Alice.Admin@Example.COM  ", RAW_PASSWORD)
            );

            assertThat(response.accessToken()).isEqualTo(TOKEN);
            assertThat(response.tokenType()).isEqualTo("Bearer");
            assertThat(response.expiresAt()).isEqualTo(EXPIRES_AT);
            assertThat(response.user().id()).isEqualTo(42L);
            assertThat(response.user().username()).isEqualTo(NORMALIZED_USERNAME);
            assertThat(response.user().role()).isEqualTo(Role.MANAGER);
            assertThat(logs.allMessages()).doesNotContain(
                    TOKEN,
                    RAW_PASSWORD,
                    passwordHash,
                    NORMALIZED_EMAIL,
                    FULL_NAME,
                    BOOTSTRAP_KEY
            );
        }

        verify(userRepository, times(1)).findByEmail(NORMALIZED_EMAIL);
        verify(userRepository, never()).findByUsername(anyString());
        verify(passwordEncoder, times(1)).matches(RAW_PASSWORD, passwordHash);
        verify(jwtTokenService, times(1)).generateToken(activeUser);
        verifyNoMoreInteractions(userRepository);
    }

    @Test
    void wrongPasswordReturnsGeneric401WithoutGeneratingToken() {
        when(userRepository.findByUsername(NORMALIZED_USERNAME))
                .thenReturn(Optional.of(activeUser));

        try (LogCapture logs = new LogCapture()) {
            ResponseStatusException exception = assertThrows(
                    ResponseStatusException.class,
                    () -> authenticationService.login(
                            request(NORMALIZED_USERNAME, WRONG_PASSWORD)
                    )
            );

            assertGenericUnauthorized(exception, WRONG_PASSWORD);
            assertThat(logs.allMessages()).doesNotContain(
                    WRONG_PASSWORD,
                    RAW_PASSWORD,
                    passwordHash,
                    TOKEN
            );
        }

        verify(passwordEncoder, times(1)).matches(WRONG_PASSWORD, passwordHash);
        verifyNoInteractions(jwtTokenService);
    }

    @Test
    void unknownUsernameReturnsGeneric401WithoutHashingOrGeneratingToken() {
        when(userRepository.findByUsername("missing.user")).thenReturn(Optional.empty());

        try (LogCapture logs = new LogCapture()) {
            ResponseStatusException exception = assertThrows(
                    ResponseStatusException.class,
                    () -> authenticationService.login(
                            request("  Missing.User  ", RAW_PASSWORD)
                    )
            );

            assertGenericUnauthorized(exception, RAW_PASSWORD);
            assertThat(logs.allMessages())
                    .doesNotContain(RAW_PASSWORD, passwordHash, TOKEN);
        }

        verify(userRepository, times(1)).findByUsername("missing.user");
        verify(userRepository, never()).findByEmail(anyString());
        verifyNoInteractions(passwordEncoder, jwtTokenService);
    }

    @Test
    void unknownEmailReturnsGeneric401WithoutHashingOrGeneratingToken() {
        when(userRepository.findByEmail("missing.user@example.com"))
                .thenReturn(Optional.empty());

        try (LogCapture logs = new LogCapture()) {
            ResponseStatusException exception = assertThrows(
                    ResponseStatusException.class,
                    () -> authenticationService.login(
                            request("  Missing.User@Example.COM  ", RAW_PASSWORD)
                    )
            );

            assertGenericUnauthorized(exception, RAW_PASSWORD);
            assertThat(logs.allMessages())
                    .doesNotContain(RAW_PASSWORD, passwordHash, TOKEN);
        }

        verify(userRepository, times(1))
                .findByEmail("missing.user@example.com");
        verify(userRepository, never()).findByUsername(anyString());
        verifyNoInteractions(passwordEncoder, jwtTokenService);
    }

    @Test
    void disabledAccountReturnsGeneric401WithoutHashingOrGeneratingToken() {
        activeUser.setEnabled(false);
        when(userRepository.findByUsername(NORMALIZED_USERNAME))
                .thenReturn(Optional.of(activeUser));

        try (LogCapture logs = new LogCapture()) {
            ResponseStatusException exception = assertThrows(
                    ResponseStatusException.class,
                    () -> authenticationService.login(
                            request("  Alice.Admin  ", RAW_PASSWORD)
                    )
            );

            assertGenericUnauthorized(exception, RAW_PASSWORD);
            assertThat(logs.allMessages())
                    .doesNotContain(RAW_PASSWORD, passwordHash, TOKEN);
        }

        verifyNoInteractions(passwordEncoder, jwtTokenService);
    }

    @Test
    void invalidLoginInputsFailGenericallyBeforeRepositoryHashingOrTokenGeneration() {
        assertRejectedBeforeLookup(null);
        assertRejectedBeforeLookup(requestWithFields(null, RAW_PASSWORD));
        assertRejectedBeforeLookup(requestWithFields("   ", RAW_PASSWORD));
        assertRejectedBeforeLookup(requestWithFields(NORMALIZED_USERNAME, null));
        assertRejectedBeforeLookup(requestWithFields(NORMALIZED_USERNAME, "short"));
        assertRejectedBeforeLookup(
                requestWithFields(NORMALIZED_USERNAME, "a".repeat(73))
        );
    }

    @Test
    void missingPasswordHashReturnsGeneric401WithoutGeneratingToken() {
        activeUser.setPasswordHash(null);
        when(userRepository.findByUsername(NORMALIZED_USERNAME))
                .thenReturn(Optional.of(activeUser));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> authenticationService.login(
                        request(NORMALIZED_USERNAME, RAW_PASSWORD)
                )
        );

        assertGenericUnauthorized(exception, RAW_PASSWORD);
        verifyNoInteractions(passwordEncoder, jwtTokenService);
    }

    @Test
    void currentUserReturnsOnlySafeSummaryFromAuthenticatedPrincipal() {
        AuthenticatedUser principal = new AuthenticatedUser(
                77L,
                "  Manager.User  ",
                Role.STOCK_KEEPER
        );

        assertThat(principal.getName()).isEqualTo("77");
        assertThat(principal.username()).isEqualTo("manager.user");

        LoginResponse.UserSummary summary = authenticationService.currentUser(principal);

        assertThat(summary.id()).isEqualTo(77L);
        assertThat(summary.username()).isEqualTo("manager.user");
        assertThat(summary.role()).isEqualTo(Role.STOCK_KEEPER);
        assertThat(summary.effectiveLanguage()).isEqualTo(Language.EN);
        assertThat(summary.companyDefaultLanguage()).isEqualTo(Language.EN);
        assertThat(summary.direction()).isEqualTo("ltr");
        assertThat(summary.toString())
                .doesNotContain(RAW_PASSWORD, passwordHash, TOKEN, BOOTSTRAP_KEY);
    }

    @Test
    void currentUserRejectsMissingPrincipalWithGeneric401() {
        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> authenticationService.currentUser(null)
        );

        assertGenericUnauthorized(exception);
    }

    @Test
    void companyDefaultEnglishWithNoPersonalOverrideResolvesEnglishLtr() {
        when(regionalSettingsRepository.findById((short) 1))
                .thenReturn(Optional.of(new RegionalSettings((short) 1, Language.EN)));
        when(userPreferenceRepository.findForUser(42L))
                .thenReturn(Optional.empty());
        clearInvocations(regionalSettingsRepository, userPreferenceRepository);
        stubSuccessfulLogin();

        LoginResponse response = authenticationService.login(
                request(NORMALIZED_USERNAME, RAW_PASSWORD)
        );

        assertThat(response.user().effectiveLanguage()).isEqualTo(Language.EN);
        assertThat(response.user().companyDefaultLanguage()).isEqualTo(Language.EN);
        assertThat(response.user().direction()).isEqualTo("ltr");
        verify(regionalSettingsRepository, times(1)).findById((short) 1);
        verify(userPreferenceRepository, times(1)).findForUser(42L);
    }

    @Test
    void companyDefaultTurkishWithNoPersonalOverrideResolvesTurkishLtr() {
        when(regionalSettingsRepository.findById((short) 1))
                .thenReturn(Optional.of(new RegionalSettings((short) 1, Language.TR)));
        when(userPreferenceRepository.findForUser(77L))
                .thenReturn(Optional.empty());
        clearInvocations(regionalSettingsRepository, userPreferenceRepository);

        LoginResponse.UserSummary summary = authenticationService.currentUser(
                new AuthenticatedUser(77L, "manager.user", Role.STOCK_KEEPER)
        );

        assertThat(summary.effectiveLanguage()).isEqualTo(Language.TR);
        assertThat(summary.companyDefaultLanguage()).isEqualTo(Language.TR);
        assertThat(summary.direction()).isEqualTo("ltr");
        verify(userPreferenceRepository, times(1)).findForUser(77L);
    }

    @Test
    void personalFrenchOverrideWinsOverEnglishCompanyDefault() {
        when(regionalSettingsRepository.findById((short) 1))
                .thenReturn(Optional.of(new RegionalSettings((short) 1, Language.EN)));
        when(userPreferenceRepository.findForUser(77L))
                .thenReturn(Optional.of(preference(77L, Language.FR)));
        clearInvocations(regionalSettingsRepository, userPreferenceRepository);

        LoginResponse.UserSummary summary = authenticationService.currentUser(
                new AuthenticatedUser(77L, "manager.user", Role.STOCK_KEEPER)
        );

        assertThat(summary.effectiveLanguage()).isEqualTo(Language.FR);
        assertThat(summary.companyDefaultLanguage()).isEqualTo(Language.EN);
        assertThat(summary.direction()).isEqualTo("ltr");
        verify(userPreferenceRepository, times(1)).findForUser(77L);
    }

    @Test
    void personalArabicOverrideWinsOverTurkishCompanyDefault() {
        when(regionalSettingsRepository.findById((short) 1))
                .thenReturn(Optional.of(new RegionalSettings((short) 1, Language.TR)));
        when(userPreferenceRepository.findForUser(42L))
                .thenReturn(Optional.of(preference(42L, Language.AR)));
        clearInvocations(regionalSettingsRepository, userPreferenceRepository);
        stubSuccessfulLogin();

        LoginResponse response = authenticationService.login(
                request(NORMALIZED_USERNAME, RAW_PASSWORD)
        );

        assertThat(response.user().effectiveLanguage()).isEqualTo(Language.AR);
        assertThat(response.user().companyDefaultLanguage()).isEqualTo(Language.TR);
        assertThat(response.user().direction()).isEqualTo("rtl");
        verify(userPreferenceRepository, times(1)).findForUser(42L);
    }

    @Test
    void missingUserPreferenceRowInheritsCompanyDefaultWithoutError() {
        when(regionalSettingsRepository.findById((short) 1))
                .thenReturn(Optional.of(new RegionalSettings((short) 1, Language.EN)));
        when(userPreferenceRepository.findForUser(77L))
                .thenReturn(Optional.empty());
        clearInvocations(regionalSettingsRepository, userPreferenceRepository);

        LoginResponse.UserSummary summary = authenticationService.currentUser(
                new AuthenticatedUser(77L, "manager.user", Role.STOCK_KEEPER)
        );

        assertThat(summary.effectiveLanguage()).isEqualTo(Language.EN);
        assertThat(summary.companyDefaultLanguage()).isEqualTo(Language.EN);
        assertThat(summary.direction()).isEqualTo("ltr");
        verify(userPreferenceRepository, times(1)).findForUser(77L);
    }

    @Test
    void nullPersonalLanguageOverrideInheritsCompanyDefault() {
        when(regionalSettingsRepository.findById((short) 1))
                .thenReturn(Optional.of(new RegionalSettings((short) 1, Language.TR)));
        when(userPreferenceRepository.findForUser(77L))
                .thenReturn(Optional.of(preference(77L, null)));
        clearInvocations(regionalSettingsRepository, userPreferenceRepository);

        LoginResponse.UserSummary summary = authenticationService.currentUser(
                new AuthenticatedUser(77L, "manager.user", Role.STOCK_KEEPER)
        );

        assertThat(summary.effectiveLanguage()).isEqualTo(Language.TR);
        assertThat(summary.companyDefaultLanguage()).isEqualTo(Language.TR);
        assertThat(summary.direction()).isEqualTo("ltr");
    }

    @Test
    void missingCompanyRegionalSettingsFailsWithControlledServerError() {
        when(regionalSettingsRepository.findById((short) 1))
                .thenReturn(Optional.empty());
        clearInvocations(regionalSettingsRepository, userPreferenceRepository);
        when(userRepository.findByUsername(NORMALIZED_USERNAME))
                .thenReturn(Optional.of(activeUser));

        ResponseStatusException loginException = assertThrows(
                ResponseStatusException.class,
                () -> authenticationService.login(
                        request(NORMALIZED_USERNAME, RAW_PASSWORD)
                )
        );

        assertCompanyDefaultMissing(loginException);
        verify(jwtTokenService, never()).generateToken(any(AppUser.class));
        verifyNoInteractions(userPreferenceRepository);

        ResponseStatusException currentUserException = assertThrows(
                ResponseStatusException.class,
                () -> authenticationService.currentUser(
                        new AuthenticatedUser(77L, "manager.user", Role.STOCK_KEEPER)
                )
        );

        assertCompanyDefaultMissing(currentUserException);
        verifyNoInteractions(userPreferenceRepository);
    }

    @Test
    void loginAndCurrentUserResolveSameLanguageFieldsForAuthenticatedUser() {
        when(regionalSettingsRepository.findById((short) 1))
                .thenReturn(Optional.of(new RegionalSettings((short) 1, Language.TR)));
        when(userPreferenceRepository.findForUser(42L))
                .thenReturn(Optional.of(preference(42L, Language.AR)));
        clearInvocations(regionalSettingsRepository, userPreferenceRepository);
        stubSuccessfulLogin();

        LoginResponse loginResponse = authenticationService.login(
                request(NORMALIZED_USERNAME, RAW_PASSWORD)
        );
        LoginResponse.UserSummary currentUser = authenticationService.currentUser(
                new AuthenticatedUser(42L, NORMALIZED_USERNAME, Role.MANAGER)
        );
        LoginResponse.UserSummary loginUser = loginResponse.user();

        assertThat(currentUser.id()).isEqualTo(loginUser.id());
        assertThat(currentUser.username()).isEqualTo(loginUser.username());
        assertThat(currentUser.role()).isEqualTo(loginUser.role());
        assertThat(currentUser.effectiveLanguage())
                .isEqualTo(loginUser.effectiveLanguage())
                .isEqualTo(Language.AR);
        assertThat(currentUser.companyDefaultLanguage())
                .isEqualTo(loginUser.companyDefaultLanguage())
                .isEqualTo(Language.TR);
        assertThat(currentUser.direction())
                .isEqualTo(loginUser.direction())
                .isEqualTo("rtl");
    }

    private void assertRejectedBeforeLookup(LoginRequest request) {
        try (LogCapture logs = new LogCapture()) {
            ResponseStatusException exception = assertThrows(
                    ResponseStatusException.class,
                    () -> authenticationService.login(request)
            );

            assertGenericUnauthorized(
                    exception,
                    request == null ? null : request.getIdentifier(),
                    request == null ? null : request.getPassword()
            );
            assertThat(logs.allMessages()).doesNotContain(
                    RAW_PASSWORD,
                    passwordHash,
                    TOKEN,
                    FULL_NAME,
                    BOOTSTRAP_KEY
            );
        }

        verifyNoInteractions(userRepository, passwordEncoder, jwtTokenService);
    }

    private void assertGenericUnauthorized(
            ResponseStatusException exception,
            String... submittedValues) {

        assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(exception.getReason()).isEqualTo("Unauthorized");
        assertThat(exception.getCause()).isNull();
        assertThat(exception.getMessage())
                .doesNotContain(
                        RAW_PASSWORD,
                        passwordHash,
                        TOKEN,
                        EMAIL,
                        FULL_NAME,
                        BOOTSTRAP_KEY
                );
        for (String submittedValue : submittedValues) {
            if (submittedValue != null && !submittedValue.isBlank()) {
                assertThat(exception.getMessage()).doesNotContain(submittedValue);
            }
        }
    }

    private void assertCompanyDefaultMissing(ResponseStatusException exception) {
        assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(exception.getReason())
                .isEqualTo("Company default language is not configured");
        assertThat(exception.getCause()).isNull();
    }

    private void stubSuccessfulLogin() {
        when(userRepository.findByUsername(NORMALIZED_USERNAME))
                .thenReturn(Optional.of(activeUser));
        stubJwtSuccess();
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

    private void stubJwtSuccess() {
        when(jwtTokenService.generateToken(any(AppUser.class)))
                .thenReturn(
                        new JwtTokenService.GeneratedToken(TOKEN, EXPIRES_AT)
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

    private static LoginRequest request(String identifier, String password) {
        return requestWithFields(identifier, password);
    }

    private static LoginRequest requestWithFields(String identifier, String password) {
        LoginRequest request = new LoginRequest();
        request.setIdentifier(identifier);
        request.setPassword(password);
        return request;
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
