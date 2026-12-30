package com.ayman.inventorymanagementsystem.controller;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.ayman.inventorymanagementsystem.config.AppSecurityProperties;
import com.ayman.inventorymanagementsystem.entity.AppUser;
import com.ayman.inventorymanagementsystem.entity.Role;
import com.ayman.inventorymanagementsystem.repository.UserRepository;
import com.ayman.inventorymanagementsystem.security.PasswordConfig;
import com.ayman.inventorymanagementsystem.service.AuthenticationService;
import com.ayman.inventorymanagementsystem.service.RegistrationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthControllerTest {

    private static final String ENDPOINT = "/api/auth/register";
    private static final String RAW_PASSWORD = "RegisterPass!123";
    private static final String NORMALIZED_USERNAME = "newuser";
    private static final String NORMALIZED_EMAIL = "new.user@example.com";
    private static final String BOOTSTRAP_MARKER = "bootstrap-admin";

    private UserRepository userRepository;
    private BCryptPasswordEncoder passwordEncoder;
    private AppSecurityProperties securityProperties;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        passwordEncoder = spy(new PasswordConfig().passwordEncoder());
        securityProperties = new AppSecurityProperties();
        RegistrationService registrationService =
                new RegistrationService(userRepository, passwordEncoder, securityProperties);
        AuthenticationService authenticationService = mock(AuthenticationService.class);

        mockMvc = MockMvcBuilders
                .standaloneSetup(new AuthController(registrationService, authenticationService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void registrationDisabledReturnsExact403WithoutRepositoryOrEncoderInteraction() throws Exception {
        securityProperties.setRegistrationEnabled(false);

        try (LogCapture logs = new LogCapture()) {
            MvcResult result = mockMvc.perform(post(ENDPOINT)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(validRegistrationJson()))
                    .andExpect(status().isForbidden())
                    .andExpect(content().json(
                            "{\"status\":403,\"message\":\"Registration is disabled\"}",
                            true))
                    .andReturn();

            String responseBody = result.getResponse().getContentAsString();

            assertThat(responseBody).doesNotContain(RAW_PASSWORD);
            assertThat(logs.allMessages()).doesNotContain(RAW_PASSWORD);
        }

        verifyNoInteractions(userRepository, passwordEncoder);
    }

    @Test
    void enabledRegistrationReturns201WithOnlyIdUsernameAndRole() throws Exception {
        securityProperties.setRegistrationEnabled(true);
        stubSuccessfulSave(42L);

        try (LogCapture logs = new LogCapture()) {
            MvcResult result = mockMvc.perform(post(ENDPOINT)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(validRegistrationJson()))
                    .andExpect(status().isCreated())
                    .andReturn();

            ArgumentCaptor<AppUser> accountCaptor = ArgumentCaptor.forClass(AppUser.class);
            verify(userRepository).saveAndFlush(accountCaptor.capture());
            AppUser createdAccount = accountCaptor.getValue();
            String passwordHash = createdAccount.getPasswordHash();

            String responseBody = result.getResponse().getContentAsString();
            assertThat(responseBody)
                    .isEqualTo("{\"id\":42,\"username\":\"newuser\",\"role\":\"VIEWER\"}");
            assertThat(responseBody)
                    .doesNotContain(
                            RAW_PASSWORD,
                            passwordHash,
                            BOOTSTRAP_MARKER,
                            NORMALIZED_EMAIL,
                            "passwordHash",
                            "bootstrapKey"
                    );

            assertThat(createdAccount.getUsername()).isEqualTo(NORMALIZED_USERNAME);
            assertThat(createdAccount.getEmail()).isEqualTo(NORMALIZED_EMAIL);
            assertThat(createdAccount.getFullName()).isEqualTo("New User");
            assertThat(createdAccount.getRole()).isEqualTo(Role.VIEWER);
            assertThat(createdAccount.getEnabled()).isTrue();
            assertThat(createdAccount.getBootstrapKey()).isNull();
            assertThat(createdAccount.getCreatedAt()).isNotNull();
            assertThat(passwordHash)
                    .matches("^\\$2[aby]\\$12\\$[./0-9A-Za-z]{53}$")
                    .doesNotContain(RAW_PASSWORD);
            assertThat(passwordEncoder.matches(RAW_PASSWORD, passwordHash)).isTrue();
            verify(passwordEncoder).encode(RAW_PASSWORD);

            assertThat(logs.allMessages())
                    .doesNotContain(RAW_PASSWORD, passwordHash, BOOTSTRAP_MARKER);
        }
    }

    @Test
    void clientSuppliedRolePrivilegeAndPersistenceFieldsCannotElevatePermissions()
            throws Exception {

        securityProperties.setRegistrationEnabled(true);
        stubSuccessfulSave(77L);

        String requestJson = """
                {
                  "username": "  NewUser  ",
                  "email": "  NEW.USER@Example.COM  ",
                  "password": "RegisterPass!123",
                  "fullName": "New User",
                  "id": 999,
                  "role": "ADMIN",
                  "roles": ["ADMIN", "MANAGER"],
                  "authorities": ["ROLE_ADMIN"],
                  "enabled": false,
                  "bootstrapKey": "bootstrap-admin",
                  "passwordHash": "attacker-supplied-hash"
                }
                """;

        try (LogCapture logs = new LogCapture()) {
            MvcResult result = mockMvc.perform(post(ENDPOINT)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(requestJson))
                    .andExpect(status().isCreated())
                    .andReturn();

            ArgumentCaptor<AppUser> accountCaptor = ArgumentCaptor.forClass(AppUser.class);
            verify(userRepository).saveAndFlush(accountCaptor.capture());
            AppUser createdAccount = accountCaptor.getValue();
            String passwordHash = createdAccount.getPasswordHash();

            String responseBody = result.getResponse().getContentAsString();
            assertThat(responseBody)
                    .isEqualTo("{\"id\":77,\"username\":\"newuser\",\"role\":\"VIEWER\"}");
            assertThat(responseBody)
                    .doesNotContain("ADMIN", "MANAGER", BOOTSTRAP_MARKER,
                            "attacker-supplied-hash", RAW_PASSWORD, passwordHash);

            assertThat(createdAccount.getUsername()).isEqualTo(NORMALIZED_USERNAME);
            assertThat(createdAccount.getEmail()).isEqualTo(NORMALIZED_EMAIL);
            assertThat(createdAccount.getRole()).isEqualTo(Role.VIEWER);
            assertThat(createdAccount.getEnabled()).isTrue();
            assertThat(createdAccount.getBootstrapKey()).isNull();
            assertThat(createdAccount.getPasswordHash())
                    .isNotEqualTo("attacker-supplied-hash")
                    .matches("^\\$2[aby]\\$12\\$[./0-9A-Za-z]{53}$");
            assertThat(passwordEncoder.matches(RAW_PASSWORD, passwordHash)).isTrue();

            assertThat(logs.allMessages())
                    .doesNotContain(RAW_PASSWORD, passwordHash,
                            BOOTSTRAP_MARKER, "attacker-supplied-hash");
        }
    }

    @Test
    void invalidPasswordReturnsSafe400WithoutRepositoryOrEncoderInteraction() throws Exception {
        securityProperties.setRegistrationEnabled(true);
        String invalidPassword = "short";
        String requestJson = registrationJsonWithPassword(invalidPassword);

        try (LogCapture logs = new LogCapture()) {
            MvcResult result = mockMvc.perform(post(ENDPOINT)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(requestJson))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.status").value(400))
                    .andExpect(jsonPath("$.message")
                            .value("Password must be between 8 and 72 UTF-8 bytes"))
                    .andReturn();

            String responseBody = result.getResponse().getContentAsString();
            assertThat(responseBody).doesNotContain(invalidPassword);
            assertThat(logs.allMessages()).doesNotContain(invalidPassword);
        }

        verifyNoInteractions(userRepository, passwordEncoder);
    }

    @Test
    void missingRequiredFieldReturnsValidationFailureWithoutSensitiveData() throws Exception {
        securityProperties.setRegistrationEnabled(true);
        String requestJson = """
                {
                  "username": "   ",
                  "email": "new.user@example.com",
                  "password": "RegisterPass!123",
                  "fullName": "New User"
                }
                """;

        try (LogCapture logs = new LogCapture()) {
            MvcResult result = mockMvc.perform(post(ENDPOINT)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(requestJson))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.status").value(400))
                    .andExpect(jsonPath("$.message").value("Validation failed"))
                    .andExpect(jsonPath("$.errors.username").value("Username is required"))
                    .andReturn();

            String responseBody = result.getResponse().getContentAsString();
            assertThat(responseBody).doesNotContain(RAW_PASSWORD);
            assertThat(logs.allMessages()).doesNotContain(RAW_PASSWORD);
        }

        verifyNoInteractions(userRepository, passwordEncoder);
    }

    @Test
    void duplicateRegistrationReturnsSafeConflictWithoutHashingOrSaving() throws Exception {
        securityProperties.setRegistrationEnabled(true);
        when(userRepository.existsByUsername(NORMALIZED_USERNAME)).thenReturn(true);

        try (LogCapture logs = new LogCapture()) {
            MvcResult result = mockMvc.perform(post(ENDPOINT)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(validRegistrationJson()))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.status").value(409))
                    .andExpect(jsonPath("$.message")
                            .value("Username or email already exists"))
                    .andExpect(content().json(
                            "{\"status\":409,\"message\":\"Username or email already exists\"}",
                            true))
                    .andReturn();

            String responseBody = result.getResponse().getContentAsString();
            assertThat(responseBody)
                    .doesNotContain(RAW_PASSWORD, BOOTSTRAP_MARKER, "database", "uk_app_users");
            assertThat(logs.allMessages())
                    .doesNotContain(RAW_PASSWORD, BOOTSTRAP_MARKER, "database", "uk_app_users");
        }

        verify(userRepository).existsByUsername(NORMALIZED_USERNAME);
        verify(userRepository, never()).existsByEmail(anyString());
        verify(userRepository, never()).saveAndFlush(any(AppUser.class));
        verifyNoInteractions(passwordEncoder);
    }

    @Test
    void duplicateEmailReturnsSafeConflictWithoutHashingOrSaving() throws Exception {
        securityProperties.setRegistrationEnabled(true);
        when(userRepository.existsByUsername(NORMALIZED_USERNAME)).thenReturn(false);
        when(userRepository.existsByEmail(NORMALIZED_EMAIL)).thenReturn(true);

        try (LogCapture logs = new LogCapture()) {
            MvcResult result = mockMvc.perform(post(ENDPOINT)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(validRegistrationJson()))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.status").value(409))
                    .andExpect(jsonPath("$.message")
                            .value("Username or email already exists"))
                    .andExpect(content().json(
                            "{\"status\":409,\"message\":\"Username or email already exists\"}",
                            true))
                    .andReturn();

            String responseBody = result.getResponse().getContentAsString();
            assertThat(responseBody)
                    .doesNotContain(RAW_PASSWORD, BOOTSTRAP_MARKER, "database", "uk_app_users");
            assertThat(logs.allMessages())
                    .doesNotContain(RAW_PASSWORD, BOOTSTRAP_MARKER, "database", "uk_app_users");
        }

        verify(userRepository).existsByUsername(NORMALIZED_USERNAME);
        verify(userRepository).existsByEmail(NORMALIZED_EMAIL);
        verify(userRepository, never()).save(any(AppUser.class));
        verify(userRepository, never()).saveAndFlush(any(AppUser.class));
        verifyNoInteractions(passwordEncoder);
    }

    @Test
    void integrityRaceOnSaveReturnsSafeConflictWithoutLeakingSensitiveDetails()
            throws Exception {

        securityProperties.setRegistrationEnabled(true);
        when(userRepository.existsByUsername(NORMALIZED_USERNAME)).thenReturn(false);
        when(userRepository.existsByEmail(NORMALIZED_EMAIL)).thenReturn(false);
        AtomicReference<AppUser> attemptedAccount = new AtomicReference<>();

        when(userRepository.saveAndFlush(any(AppUser.class))).thenAnswer(invocation -> {
            AppUser attempted = invocation.getArgument(0);
            attemptedAccount.set(attempted);
            throw new DataIntegrityViolationException(
                    "simulated duplicate key for hash "
                            + attempted.getPasswordHash()
                            + " and password "
                            + RAW_PASSWORD
                            + " marker "
                            + BOOTSTRAP_MARKER
            );
        });

        try (LogCapture logs = new LogCapture()) {
            MvcResult result = mockMvc.perform(post(ENDPOINT)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(validRegistrationJson()))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.status").value(409))
                    .andExpect(jsonPath("$.message")
                            .value("Username or email already exists"))
                    .andExpect(content().json(
                            "{\"status\":409,\"message\":\"Username or email already exists\"}",
                            true))
                    .andReturn();

            AppUser attempted = attemptedAccount.get();
            assertThat(attempted).isNotNull();
            String attemptedHash = attempted.getPasswordHash();
            assertThat(attemptedHash)
                    .matches("^\\$2[aby]\\$12\\$[./0-9A-Za-z]{53}$");

            String responseBody = result.getResponse().getContentAsString();
            assertThat(responseBody)
                    .doesNotContain(
                            RAW_PASSWORD,
                            attemptedHash,
                            BOOTSTRAP_MARKER,
                            "simulated duplicate key",
                            "uk_app_users"
                    );
            assertThat(logs.allMessages())
                    .doesNotContain(
                            RAW_PASSWORD,
                            attemptedHash,
                            BOOTSTRAP_MARKER,
                            "simulated duplicate key",
                            "uk_app_users"
                    );
        }

        verify(userRepository).existsByUsername(NORMALIZED_USERNAME);
        verify(userRepository).existsByEmail(NORMALIZED_EMAIL);
        verify(userRepository, times(1)).saveAndFlush(any(AppUser.class));
        verify(userRepository, never()).save(any(AppUser.class));
        verify(passwordEncoder, times(1)).encode(RAW_PASSWORD);
    }

    private void stubSuccessfulSave(long assignedId) {
        when(userRepository.existsByUsername(NORMALIZED_USERNAME)).thenReturn(false);
        when(userRepository.existsByEmail(NORMALIZED_EMAIL)).thenReturn(false);
        when(userRepository.saveAndFlush(any(AppUser.class))).thenAnswer(invocation -> {
            AppUser account = invocation.getArgument(0);
            account.setId(assignedId);
            return account;
        });
    }

    private static String validRegistrationJson() {
        return """
                {
                  "username": "  NewUser  ",
                  "email": "  NEW.USER@Example.COM  ",
                  "password": "RegisterPass!123",
                  "fullName": "New User"
                }
                """;
    }

    private static String registrationJsonWithPassword(String password) {
        return """
                {
                  "username": "  NewUser  ",
                  "email": "  NEW.USER@Example.COM  ",
                  "password": "%s",
                  "fullName": "New User"
                }
                """.formatted(password);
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
