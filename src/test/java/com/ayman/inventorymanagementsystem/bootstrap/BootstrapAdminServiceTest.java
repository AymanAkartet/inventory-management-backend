package com.ayman.inventorymanagementsystem.bootstrap;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.ayman.inventorymanagementsystem.config.BootstrapAdminProperties;
import com.ayman.inventorymanagementsystem.entity.AppUser;
import com.ayman.inventorymanagementsystem.entity.Role;
import com.ayman.inventorymanagementsystem.exception.InvalidPasswordException;
import com.ayman.inventorymanagementsystem.repository.UserRepository;
import com.ayman.inventorymanagementsystem.security.PasswordConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class BootstrapAdminServiceTest {

    private static final String RAW_PASSWORD = "BootstrapPass!123";
    private static final String NORMALIZED_USERNAME = "bootstrapadmin";
    private static final String NORMALIZED_EMAIL = "bootstrap.admin@example.com";
    private static final String FULL_NAME = "Bootstrap Admin";

    private UserRepository userRepository;
    private BCryptPasswordEncoder passwordEncoder;
    private BootstrapAdminService service;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        passwordEncoder = spy(new PasswordConfig().passwordEncoder());
        service = new BootstrapAdminService(userRepository, passwordEncoder);
    }

    @Test
    void bootstrapMethodRunsInsideOneTransaction() throws Exception {
        Transactional transactional = BootstrapAdminService.class
                .getMethod("bootstrapAdmin", BootstrapAdminProperties.class)
                .getAnnotation(Transactional.class);

        assertThat(transactional).isNotNull();
    }

    @Test
    void incompleteConfigurationFailsBeforeRepositoryAccess() {
        BootstrapAdminProperties properties = validProperties();
        properties.setFullName("   ");

        try (LogCapture logs = new LogCapture()) {
            IllegalStateException exception = assertThrows(
                    IllegalStateException.class,
                    () -> service.bootstrapAdmin(properties)
            );

            assertThat(exception.getMessage())
                    .isEqualTo("Bootstrap admin configuration is incomplete");
            assertThat(exception.getCause()).isNull();
            assertThat(logs.allMessages()).doesNotContain(RAW_PASSWORD);
        }

        verifyNoInteractions(userRepository);
        verify(passwordEncoder, never()).encode(anyString());
    }

    @Test
    void invalidPasswordFailsBeforeSavingOrEncoding() {
        BootstrapAdminProperties properties = validProperties();
        String invalidPassword = "short";
        properties.setPassword(invalidPassword);

        try (LogCapture logs = new LogCapture()) {
            InvalidPasswordException exception = assertThrows(
                    InvalidPasswordException.class,
                    () -> service.bootstrapAdmin(properties)
            );

            assertEquals(InvalidPasswordException.MESSAGE, exception.getMessage());
            assertThat(exception.getMessage()).doesNotContain(invalidPassword);
            assertThat(exception.getCause()).isNull();
            assertThat(logs.allMessages()).doesNotContain(invalidPassword);
        }

        verifyNoInteractions(userRepository);
        verify(passwordEncoder, never()).encode(anyString());
    }

    @Test
    void validConfigurationCreatesEnabledAdminWithNormalizedIdentifiersAndStrongHash() {
        stubLookups(Optional.empty(), Optional.empty(), Optional.empty());

        try (LogCapture logs = new LogCapture()) {
            service.bootstrapAdmin(validProperties());

            ArgumentCaptor<AppUser> userCaptor = ArgumentCaptor.forClass(AppUser.class);
            InOrder orderedRepositoryCalls = inOrder(userRepository);
            orderedRepositoryCalls.verify(userRepository)
                    .findByBootstrapKey(BootstrapAdminService.BOOTSTRAP_KEY);
            orderedRepositoryCalls.verify(userRepository)
                    .findByUsername(NORMALIZED_USERNAME);
            orderedRepositoryCalls.verify(userRepository)
                    .findByEmail(NORMALIZED_EMAIL);
            orderedRepositoryCalls.verify(userRepository)
                    .saveAndFlush(userCaptor.capture());
            orderedRepositoryCalls.verifyNoMoreInteractions();

            AppUser createdAdmin = userCaptor.getValue();
            String passwordHash = createdAdmin.getPasswordHash();

            assertThat(createdAdmin.getId()).isNull();
            assertThat(createdAdmin.getUsername()).isEqualTo(NORMALIZED_USERNAME);
            assertThat(createdAdmin.getEmail()).isEqualTo(NORMALIZED_EMAIL);
            assertThat(createdAdmin.getFullName()).isEqualTo(FULL_NAME);
            assertThat(createdAdmin.getRole()).isEqualTo(Role.ADMIN);
            assertThat(createdAdmin.getEnabled()).isTrue();
            assertThat(createdAdmin.getBootstrapKey())
                    .isEqualTo(BootstrapAdminService.BOOTSTRAP_KEY);
            assertThat(createdAdmin.getCreatedAt()).isNotNull();

            assertThat(passwordHash)
                    .isNotNull()
                    .isNotEqualTo(RAW_PASSWORD)
                    .doesNotContain(RAW_PASSWORD)
                    .matches("^\\$2[aby]\\$12\\$[./0-9A-Za-z]{53}$");
            assertThat(passwordEncoder.matches(RAW_PASSWORD, passwordHash)).isTrue();
            assertThat(passwordEncoder.matches("WrongPassword!123", passwordHash)).isFalse();
            verify(passwordEncoder).encode(RAW_PASSWORD);
            verify(userRepository, never()).save(any(AppUser.class));

            assertThat(logs.allMessages())
                    .doesNotContain(RAW_PASSWORD)
                    .doesNotContain(passwordHash);
        }
    }

    @Test
    void matchingMarkedAdminSkipsWithoutMutatingAnyField() {
        AppUser markerAccount = existingUser(
                7L,
                NORMALIZED_USERNAME,
                NORMALIZED_EMAIL,
                Role.ADMIN,
                true,
                BootstrapAdminService.BOOTSTRAP_KEY,
                "Original Full Name",
                "existing-hash-placeholder"
        );
        stubLookups(
                Optional.of(markerAccount),
                Optional.of(markerAccount),
                Optional.of(markerAccount)
        );
        LocalDateTime originalCreatedAt = markerAccount.getCreatedAt();

        try (LogCapture logs = new LogCapture()) {
            service.bootstrapAdmin(validProperties());

            assertThat(markerAccount.getId()).isEqualTo(7L);
            assertThat(markerAccount.getUsername()).isEqualTo(NORMALIZED_USERNAME);
            assertThat(markerAccount.getEmail()).isEqualTo(NORMALIZED_EMAIL);
            assertThat(markerAccount.getRole()).isEqualTo(Role.ADMIN);
            assertThat(markerAccount.getEnabled()).isTrue();
            assertThat(markerAccount.getBootstrapKey())
                    .isEqualTo(BootstrapAdminService.BOOTSTRAP_KEY);
            assertThat(markerAccount.getFullName()).isEqualTo("Original Full Name");
            assertThat(markerAccount.getPasswordHash())
                    .isEqualTo("existing-hash-placeholder");
            assertThat(markerAccount.getCreatedAt()).isEqualTo(originalCreatedAt);
            assertThat(logs.allMessages()).doesNotContain(RAW_PASSWORD, "existing-hash-placeholder");
        }

        verifyLookupsOnce();
        verify(passwordEncoder, never()).encode(anyString());
        verify(userRepository, never()).save(any(AppUser.class));
        verify(userRepository, never()).saveAndFlush(any(AppUser.class));
    }

    @Test
    void markedAdminWithChangedConfigurationFailsWithoutMutation() {
        AppUser markerAccount = existingUser(
                7L,
                "former-admin",
                "former-admin@example.com",
                Role.ADMIN,
                true,
                BootstrapAdminService.BOOTSTRAP_KEY,
                "Original Full Name",
                "existing-hash-placeholder"
        );
        stubLookups(Optional.of(markerAccount), Optional.empty(), Optional.empty());

        try (LogCapture logs = new LogCapture()) {
            IllegalStateException exception = assertThrows(
                    IllegalStateException.class,
                    () -> service.bootstrapAdmin(validProperties())
            );

            assertSafeException(
                    exception,
                    "Existing bootstrap admin account does not match the configured bootstrap admin",
                    RAW_PASSWORD,
                    "existing-hash-placeholder"
            );
            assertThat(markerAccount.getUsername()).isEqualTo("former-admin");
            assertThat(markerAccount.getEmail()).isEqualTo("former-admin@example.com");
            assertThat(markerAccount.getRole()).isEqualTo(Role.ADMIN);
            assertThat(markerAccount.getEnabled()).isTrue();
            assertThat(markerAccount.getBootstrapKey())
                    .isEqualTo(BootstrapAdminService.BOOTSTRAP_KEY);
            assertThat(markerAccount.getFullName()).isEqualTo("Original Full Name");
            assertThat(markerAccount.getPasswordHash())
                    .isEqualTo("existing-hash-placeholder");
            assertThat(logs.allMessages()).doesNotContain(RAW_PASSWORD, "existing-hash-placeholder");
        }

        verifyLookupsOnce();
        verifyNoSaveOrEncode();
    }

    @Test
    void disabledMarkedAdminFailsWithoutMutation() {
        AppUser markerAccount = existingUser(
                7L,
                NORMALIZED_USERNAME,
                NORMALIZED_EMAIL,
                Role.ADMIN,
                false,
                BootstrapAdminService.BOOTSTRAP_KEY,
                FULL_NAME,
                "existing-hash-placeholder"
        );
        stubLookups(
                Optional.of(markerAccount),
                Optional.of(markerAccount),
                Optional.of(markerAccount)
        );

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> service.bootstrapAdmin(validProperties())
        );

        assertSafeException(
                exception,
                "Existing bootstrap admin account does not match the configured bootstrap admin",
                RAW_PASSWORD,
                "existing-hash-placeholder"
        );
        assertThat(markerAccount.getEnabled()).isFalse();
        assertThat(markerAccount.getRole()).isEqualTo(Role.ADMIN);
        assertThat(markerAccount.getBootstrapKey())
                .isEqualTo(BootstrapAdminService.BOOTSTRAP_KEY);
        assertThat(markerAccount.getPasswordHash()).isEqualTo("existing-hash-placeholder");

        verifyLookupsOnce();
        verifyNoSaveOrEncode();
    }

    @Test
    void nonAdminMarkedAccountFailsWithoutMutation() {
        AppUser markerAccount = existingUser(
                7L,
                NORMALIZED_USERNAME,
                NORMALIZED_EMAIL,
                Role.MANAGER,
                true,
                BootstrapAdminService.BOOTSTRAP_KEY,
                FULL_NAME,
                "existing-hash-placeholder"
        );
        stubLookups(
                Optional.of(markerAccount),
                Optional.of(markerAccount),
                Optional.of(markerAccount)
        );

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> service.bootstrapAdmin(validProperties())
        );

        assertSafeException(
                exception,
                "Existing bootstrap admin account does not match the configured bootstrap admin",
                RAW_PASSWORD,
                "existing-hash-placeholder"
        );
        assertThat(markerAccount.getRole()).isEqualTo(Role.MANAGER);
        assertThat(markerAccount.getEnabled()).isTrue();
        assertThat(markerAccount.getBootstrapKey())
                .isEqualTo(BootstrapAdminService.BOOTSTRAP_KEY);
        assertThat(markerAccount.getPasswordHash()).isEqualTo("existing-hash-placeholder");

        verifyLookupsOnce();
        verifyNoSaveOrEncode();
    }

    @Test
    void existingUnmarkedUsernameFailsWithoutAdoptionOrPromotion() {
        AppUser existingAccount = existingUser(
                11L,
                NORMALIZED_USERNAME,
                "other-user@example.com",
                Role.VIEWER,
                true,
                null,
                "Other User",
                "unmarked-username-hash"
        );
        stubLookups(Optional.empty(), Optional.of(existingAccount), Optional.empty());

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> service.bootstrapAdmin(validProperties())
        );

        assertSafeException(
                exception,
                "A user account already exists for the configured bootstrap admin",
                RAW_PASSWORD,
                "unmarked-username-hash"
        );
        assertThat(existingAccount.getUsername()).isEqualTo(NORMALIZED_USERNAME);
        assertThat(existingAccount.getEmail()).isEqualTo("other-user@example.com");
        assertThat(existingAccount.getRole()).isEqualTo(Role.VIEWER);
        assertThat(existingAccount.getEnabled()).isTrue();
        assertThat(existingAccount.getBootstrapKey()).isNull();
        assertThat(existingAccount.getPasswordHash()).isEqualTo("unmarked-username-hash");

        verifyLookupsOnce();
        verifyNoSaveOrEncode();
    }

    @Test
    void existingUnmarkedEmailFailsWithoutAdoptionOrPromotion() {
        AppUser existingAccount = existingUser(
                12L,
                "other-username",
                NORMALIZED_EMAIL,
                Role.STOCK_KEEPER,
                true,
                null,
                "Other User",
                "unmarked-email-hash"
        );
        stubLookups(Optional.empty(), Optional.empty(), Optional.of(existingAccount));

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> service.bootstrapAdmin(validProperties())
        );

        assertSafeException(
                exception,
                "A user account already exists for the configured bootstrap admin",
                RAW_PASSWORD,
                "unmarked-email-hash"
        );
        assertThat(existingAccount.getUsername()).isEqualTo("other-username");
        assertThat(existingAccount.getEmail()).isEqualTo(NORMALIZED_EMAIL);
        assertThat(existingAccount.getRole()).isEqualTo(Role.STOCK_KEEPER);
        assertThat(existingAccount.getEnabled()).isTrue();
        assertThat(existingAccount.getBootstrapKey()).isNull();
        assertThat(existingAccount.getPasswordHash()).isEqualTo("unmarked-email-hash");

        verifyLookupsOnce();
        verifyNoSaveOrEncode();
    }

    @Test
    void usernameAndEmailBelongingToDifferentAccountsFailsSafely() {
        AppUser usernameAccount = existingUser(
                21L,
                NORMALIZED_USERNAME,
                "first-user@example.com",
                Role.MANAGER,
                true,
                null,
                "First User",
                "first-account-hash"
        );
        AppUser emailAccount = existingUser(
                22L,
                "second-user",
                NORMALIZED_EMAIL,
                Role.VIEWER,
                true,
                null,
                "Second User",
                "second-account-hash"
        );
        stubLookups(
                Optional.empty(),
                Optional.of(usernameAccount),
                Optional.of(emailAccount)
        );

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> service.bootstrapAdmin(validProperties())
        );

        assertSafeException(
                exception,
                "Bootstrap admin username and email belong to different accounts",
                RAW_PASSWORD,
                "first-account-hash",
                "second-account-hash"
        );
        assertThat(usernameAccount.getRole()).isEqualTo(Role.MANAGER);
        assertThat(usernameAccount.getBootstrapKey()).isNull();
        assertThat(usernameAccount.getEmail()).isEqualTo("first-user@example.com");
        assertThat(emailAccount.getRole()).isEqualTo(Role.VIEWER);
        assertThat(emailAccount.getBootstrapKey()).isNull();
        assertThat(emailAccount.getUsername()).isEqualTo("second-user");

        verifyLookupsOnce();
        verifyNoSaveOrEncode();
    }

    @Test
    void markedAdminIdentifiersConflictingWithAnotherAccountFailsSafely() {
        AppUser markerAccount = existingUser(
                7L,
                NORMALIZED_USERNAME,
                NORMALIZED_EMAIL,
                Role.ADMIN,
                true,
                BootstrapAdminService.BOOTSTRAP_KEY,
                FULL_NAME,
                "existing-hash-placeholder"
        );
        AppUser conflictingEmailAccount = existingUser(
                8L,
                "other-user",
                NORMALIZED_EMAIL,
                Role.VIEWER,
                true,
                null,
                "Other User",
                "conflicting-account-hash"
        );
        stubLookups(
                Optional.of(markerAccount),
                Optional.empty(),
                Optional.of(conflictingEmailAccount)
        );

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> service.bootstrapAdmin(validProperties())
        );

        assertSafeException(
                exception,
                "Bootstrap admin identifiers conflict with existing accounts",
                RAW_PASSWORD,
                "existing-hash-placeholder",
                "conflicting-account-hash"
        );
        assertThat(markerAccount.getRole()).isEqualTo(Role.ADMIN);
        assertThat(markerAccount.getBootstrapKey())
                .isEqualTo(BootstrapAdminService.BOOTSTRAP_KEY);
        assertThat(conflictingEmailAccount.getRole()).isEqualTo(Role.VIEWER);
        assertThat(conflictingEmailAccount.getBootstrapKey()).isNull();

        verifyLookupsOnce();
        verifyNoSaveOrEncode();
    }

    @Test
    void integrityRaceOnFlushFailsSafelyWithoutRetryOrAdoption() {
        stubLookups(Optional.empty(), Optional.empty(), Optional.empty());
        AtomicReference<AppUser> attemptedAccount = new AtomicReference<>();

        when(userRepository.saveAndFlush(any(AppUser.class))).thenAnswer(invocation -> {
            AppUser attempted = invocation.getArgument(0);
            attemptedAccount.set(attempted);
            throw new DataIntegrityViolationException(
                    "simulated uniqueness conflict for hash "
                            + attempted.getPasswordHash()
                            + " and password "
                            + RAW_PASSWORD
            );
        });

        try (LogCapture logs = new LogCapture()) {
            IllegalStateException exception = assertThrows(
                    IllegalStateException.class,
                    () -> service.bootstrapAdmin(validProperties())
            );

            AppUser attempted = attemptedAccount.get();
            assertThat(attempted).isNotNull();
            String attemptedHash = attempted.getPasswordHash();
            assertThat(attemptedHash)
                    .matches("^\\$2[aby]\\$12\\$[./0-9A-Za-z]{53}$");

            assertSafeException(
                    exception,
                    "Bootstrap admin account could not be created safely",
                    RAW_PASSWORD,
                    attemptedHash,
                    "simulated uniqueness conflict"
            );
            assertThat(logs.allMessages())
                    .doesNotContain(RAW_PASSWORD, attemptedHash, "simulated uniqueness conflict");
        }

        verifyLookupsOnce();
        verify(userRepository, times(1)).saveAndFlush(any(AppUser.class));
        verify(userRepository, never()).save(any(AppUser.class));
        verify(passwordEncoder, times(1)).encode(RAW_PASSWORD);
        verifyNoMoreInteractions(userRepository);
    }

    private void stubLookups(
            Optional<AppUser> marker,
            Optional<AppUser> username,
            Optional<AppUser> email) {

        when(userRepository.findByBootstrapKey(BootstrapAdminService.BOOTSTRAP_KEY))
                .thenReturn(marker);
        when(userRepository.findByUsername(NORMALIZED_USERNAME)).thenReturn(username);
        when(userRepository.findByEmail(NORMALIZED_EMAIL)).thenReturn(email);
    }

    private void verifyLookupsOnce() {
        verify(userRepository, times(1))
                .findByBootstrapKey(BootstrapAdminService.BOOTSTRAP_KEY);
        verify(userRepository, times(1)).findByUsername(NORMALIZED_USERNAME);
        verify(userRepository, times(1)).findByEmail(NORMALIZED_EMAIL);
    }

    private void verifyNoSaveOrEncode() {
        verify(userRepository, never()).save(any(AppUser.class));
        verify(userRepository, never()).saveAndFlush(any(AppUser.class));
        verify(passwordEncoder, never()).encode(anyString());
    }

    private static void assertSafeException(
            IllegalStateException exception,
            String expectedMessage,
            String... sensitiveValues) {

        assertThat(exception.getMessage()).isEqualTo(expectedMessage);
        assertThat(exception.getCause()).isNull();
        for (String sensitiveValue : sensitiveValues) {
            assertThat(exception.getMessage()).doesNotContain(sensitiveValue);
        }
    }

    private static BootstrapAdminProperties validProperties() {
        BootstrapAdminProperties properties = new BootstrapAdminProperties();
        properties.setUsername("  BootStrapAdmin  ");
        properties.setEmail("  BOOTSTRAP.ADMIN@Example.COM  ");
        properties.setPassword(RAW_PASSWORD);
        properties.setFullName(FULL_NAME);
        return properties;
    }

    private static AppUser existingUser(
            Long id,
            String username,
            String email,
            Role role,
            boolean enabled,
            String bootstrapKey,
            String fullName,
            String passwordHash) {

        AppUser user = new AppUser();
        user.setId(id);
        user.setUsername(username);
        user.setEmail(email);
        user.setRole(role);
        user.setEnabled(enabled);
        user.setBootstrapKey(bootstrapKey);
        user.setFullName(fullName);
        user.setPasswordHash(passwordHash);
        user.setCreatedAt(LocalDateTime.now().minusDays(1));
        return user;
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
