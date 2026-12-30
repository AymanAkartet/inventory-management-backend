package com.ayman.inventorymanagementsystem.service;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.ayman.inventorymanagementsystem.config.AppSecurityProperties;
import com.ayman.inventorymanagementsystem.dto.RegistrationRequest;
import com.ayman.inventorymanagementsystem.dto.RegistrationResponse;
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
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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

class RegistrationServiceTest {

    private static final String RAW_PASSWORD = "RegisterPass!123";
    private static final String NORMALIZED_USERNAME = "newuser";
    private static final String NORMALIZED_EMAIL = "new.user@example.com";
    private static final String FULL_NAME = "New User";
    private static final String BOOTSTRAP_MARKER = "bootstrap-admin";
    private static final String DUPLICATE_MESSAGE = "Username or email already exists";

    private UserRepository userRepository;
    private BCryptPasswordEncoder passwordEncoder;
    private AppSecurityProperties securityProperties;
    private RegistrationService registrationService;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        passwordEncoder = spy(new PasswordConfig().passwordEncoder());
        securityProperties = new AppSecurityProperties();
        securityProperties.setRegistrationEnabled(true);
        registrationService =
                new RegistrationService(userRepository, passwordEncoder, securityProperties);
    }

    @Test
    void registerMethodRunsInsideOneTransaction() throws Exception {
        Transactional transactional = RegistrationService.class
                .getMethod("register", RegistrationRequest.class)
                .getAnnotation(Transactional.class);

        assertThat(transactional).isNotNull();
    }

    @Test
    void registrationDisabledFailsBeforeRepositoryOrEncoderInteraction() {
        securityProperties.setRegistrationEnabled(false);

        try (LogCapture logs = new LogCapture()) {
            ResponseStatusException exception = assertThrows(
                    ResponseStatusException.class,
                    () -> registrationService.register(validRequest())
            );

            assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(exception.getReason()).isEqualTo("Registration is disabled");
            assertThat(exception.getCause()).isNull();
            assertThat(logs.allMessages()).doesNotContain(RAW_PASSWORD);
        }

        verifyNoInteractions(userRepository, passwordEncoder);
    }

    @Test
    void missingRequiredFieldsFailBeforeRepositoryOrEncoderInteraction() {
        List<Consumer<RegistrationRequest>> missingFieldMutations = List.of(
                request -> request.setUsername(null),
                request -> request.setUsername("   "),
                request -> request.setEmail(""),
                request -> request.setPassword(null),
                request -> request.setFullName("\t ")
        );

        for (Consumer<RegistrationRequest> mutation : missingFieldMutations) {
            RegistrationRequest request = validRequest();
            mutation.accept(request);

            try (LogCapture logs = new LogCapture()) {
                ResponseStatusException exception = assertThrows(
                        ResponseStatusException.class,
                        () -> registrationService.register(request)
                );

                assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                assertThat(exception.getReason())
                        .isEqualTo("Required registration fields are missing");
                assertThat(exception.getCause()).isNull();
                assertThat(logs.allMessages()).doesNotContain(RAW_PASSWORD);
            }
        }

        ResponseStatusException nullRequestException = assertThrows(
                ResponseStatusException.class,
                () -> registrationService.register(null)
        );
        assertThat(nullRequestException.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        verifyNoInteractions(userRepository, passwordEncoder);
    }

    @Test
    void invalidPasswordFailsBeforeRepositoryLookupOrHashing() {
        RegistrationRequest request = validRequest();
        String invalidPassword = "short";
        request.setPassword(invalidPassword);

        try (LogCapture logs = new LogCapture()) {
            InvalidPasswordException exception = assertThrows(
                    InvalidPasswordException.class,
                    () -> registrationService.register(request)
            );

            assertEquals(InvalidPasswordException.MESSAGE, exception.getMessage());
            assertThat(exception.getMessage()).doesNotContain(invalidPassword);
            assertThat(exception.getCause()).isNull();
            assertThat(logs.allMessages()).doesNotContain(invalidPassword);
        }

        verifyNoInteractions(userRepository, passwordEncoder);
    }

    @Test
    void validRegistrationCreatesEnabledViewerWithNormalizedIdentifiersAndBcryptHash() {
        when(userRepository.existsByUsername(NORMALIZED_USERNAME)).thenReturn(false);
        when(userRepository.existsByEmail(NORMALIZED_EMAIL)).thenReturn(false);
        when(userRepository.saveAndFlush(any(AppUser.class))).thenAnswer(invocation -> {
            AppUser account = invocation.getArgument(0);
            account.setId(42L);
            return account;
        });

        try (LogCapture logs = new LogCapture()) {
            RegistrationResponse response = registrationService.register(validRequest());

            ArgumentCaptor<AppUser> accountCaptor = ArgumentCaptor.forClass(AppUser.class);
            InOrder orderedRepositoryCalls = inOrder(userRepository);
            orderedRepositoryCalls.verify(userRepository)
                    .existsByUsername(NORMALIZED_USERNAME);
            orderedRepositoryCalls.verify(userRepository)
                    .existsByEmail(NORMALIZED_EMAIL);
            orderedRepositoryCalls.verify(userRepository)
                    .saveAndFlush(accountCaptor.capture());
            orderedRepositoryCalls.verifyNoMoreInteractions();

            AppUser createdAccount = accountCaptor.getValue();
            String passwordHash = createdAccount.getPasswordHash();

            assertThat(createdAccount.getId()).isEqualTo(42L);
            assertThat(createdAccount.getUsername()).isEqualTo(NORMALIZED_USERNAME);
            assertThat(createdAccount.getEmail()).isEqualTo(NORMALIZED_EMAIL);
            assertThat(createdAccount.getFullName()).isEqualTo(FULL_NAME);
            assertThat(createdAccount.getRole()).isEqualTo(Role.VIEWER);
            assertThat(createdAccount.getEnabled()).isTrue();
            assertThat(createdAccount.getBootstrapKey()).isNull();
            assertThat(createdAccount.getCreatedAt()).isNotNull();

            assertThat(passwordHash)
                    .isNotNull()
                    .isNotEqualTo(RAW_PASSWORD)
                    .doesNotContain(RAW_PASSWORD)
                    .matches("^\\$2[aby]\\$12\\$[./0-9A-Za-z]{53}$");
            assertThat(passwordEncoder.matches(RAW_PASSWORD, passwordHash)).isTrue();
            assertThat(passwordEncoder.matches("WrongPassword!123", passwordHash)).isFalse();
            verify(passwordEncoder).encode(RAW_PASSWORD);
            verify(userRepository, never()).save(any(AppUser.class));

            assertThat(response.getId()).isEqualTo(42L);
            assertThat(response.getUsername()).isEqualTo(NORMALIZED_USERNAME);
            assertThat(response.getRole()).isEqualTo(Role.VIEWER);
            assertThat(response.toString())
                    .doesNotContain(RAW_PASSWORD, passwordHash, BOOTSTRAP_MARKER);
            assertThat(logs.allMessages())
                    .doesNotContain(RAW_PASSWORD, passwordHash, BOOTSTRAP_MARKER);
        }
    }

    @Test
    void duplicateUsernameFailsSafelyWithoutHashingOrSaving() {
        when(userRepository.existsByUsername(NORMALIZED_USERNAME)).thenReturn(true);

        try (LogCapture logs = new LogCapture()) {
            ResponseStatusException exception = assertThrows(
                    ResponseStatusException.class,
                    () -> registrationService.register(validRequest())
            );

            assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(exception.getReason()).isEqualTo(DUPLICATE_MESSAGE);
            assertThat(exception.getCause()).isNull();
            assertThat(exception.getMessage())
                    .doesNotContain(RAW_PASSWORD, BOOTSTRAP_MARKER, "database");
            assertThat(logs.allMessages())
                    .doesNotContain(RAW_PASSWORD, BOOTSTRAP_MARKER, "database");
        }

        verify(userRepository, times(1)).existsByUsername(NORMALIZED_USERNAME);
        verify(userRepository, never()).existsByEmail(anyString());
        verify(userRepository, never()).save(any(AppUser.class));
        verify(userRepository, never()).saveAndFlush(any(AppUser.class));
        verifyNoInteractions(passwordEncoder);
    }

    @Test
    void duplicateEmailFailsSafelyWithoutHashingOrSaving() {
        when(userRepository.existsByUsername(NORMALIZED_USERNAME)).thenReturn(false);
        when(userRepository.existsByEmail(NORMALIZED_EMAIL)).thenReturn(true);

        try (LogCapture logs = new LogCapture()) {
            ResponseStatusException exception = assertThrows(
                    ResponseStatusException.class,
                    () -> registrationService.register(validRequest())
            );

            assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(exception.getReason()).isEqualTo(DUPLICATE_MESSAGE);
            assertThat(exception.getCause()).isNull();
            assertThat(exception.getMessage())
                    .doesNotContain(RAW_PASSWORD, BOOTSTRAP_MARKER, "database");
            assertThat(logs.allMessages())
                    .doesNotContain(RAW_PASSWORD, BOOTSTRAP_MARKER, "database");
        }

        verify(userRepository, times(1)).existsByUsername(NORMALIZED_USERNAME);
        verify(userRepository, times(1)).existsByEmail(NORMALIZED_EMAIL);
        verify(userRepository, never()).save(any(AppUser.class));
        verify(userRepository, never()).saveAndFlush(any(AppUser.class));
        verifyNoInteractions(passwordEncoder);
    }

    @Test
    void integrityRaceOnFlushFailsSafelyWithoutLeakingDatabaseDetails() {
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
            );
        });

        try (LogCapture logs = new LogCapture()) {
            ResponseStatusException exception = assertThrows(
                    ResponseStatusException.class,
                    () -> registrationService.register(validRequest())
            );

            AppUser attempted = attemptedAccount.get();
            assertThat(attempted).isNotNull();
            String attemptedHash = attempted.getPasswordHash();
            assertThat(attemptedHash)
                    .matches("^\\$2[aby]\\$12\\$[./0-9A-Za-z]{53}$");

            assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(exception.getReason()).isEqualTo(DUPLICATE_MESSAGE);
            assertThat(exception.getCause()).isNull();
            assertThat(exception.getMessage())
                    .doesNotContain(
                            RAW_PASSWORD,
                            attemptedHash,
                            BOOTSTRAP_MARKER,
                            "simulated duplicate key"
                    );
            assertThat(logs.allMessages())
                    .doesNotContain(
                            RAW_PASSWORD,
                            attemptedHash,
                            BOOTSTRAP_MARKER,
                            "simulated duplicate key"
                    );
        }

        verify(userRepository, times(1)).existsByUsername(NORMALIZED_USERNAME);
        verify(userRepository, times(1)).existsByEmail(NORMALIZED_EMAIL);
        verify(userRepository, times(1)).saveAndFlush(any(AppUser.class));
        verify(userRepository, never()).save(any(AppUser.class));
        verify(passwordEncoder, times(1)).encode(RAW_PASSWORD);
        verifyNoMoreInteractions(userRepository);
    }

    private static RegistrationRequest validRequest() {
        RegistrationRequest request = new RegistrationRequest();
        request.setUsername("  NewUser  ");
        request.setEmail("  NEW.USER@Example.COM  ");
        request.setPassword(RAW_PASSWORD);
        request.setFullName(FULL_NAME);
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
