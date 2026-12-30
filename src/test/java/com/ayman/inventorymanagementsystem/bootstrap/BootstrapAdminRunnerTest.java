package com.ayman.inventorymanagementsystem.bootstrap;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.ayman.inventorymanagementsystem.config.BootstrapAdminProperties;
import com.ayman.inventorymanagementsystem.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.same;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

class BootstrapAdminRunnerTest {

    private static final String CONFIGURED_USERNAME = "bootstrap-user-value";
    private static final String CONFIGURED_EMAIL = "bootstrap-admin@example.com";
    private static final String CONFIGURED_PASSWORD = "BootstrapPass!123";
    private static final String CONFIGURED_FULL_NAME = "Bootstrap Admin Name";

    @Test
    void allBlankOrWhitespaceFieldsSkipWithoutRepositoryInteractions() {
        List<BootstrapAdminProperties> blankConfigurations = List.of(
                new BootstrapAdminProperties(),
                whitespaceProperties()
        );

        for (BootstrapAdminProperties properties : blankConfigurations) {
            UserRepository userRepository = mock(UserRepository.class);
            BCryptPasswordEncoder passwordEncoder = mock(BCryptPasswordEncoder.class);
            BootstrapAdminService service =
                    new BootstrapAdminService(userRepository, passwordEncoder);
            BootstrapAdminRunner runner = new BootstrapAdminRunner(properties, service);

            runner.run(mock(ApplicationArguments.class));

            verifyNoInteractions(userRepository, passwordEncoder);
        }
    }

    @Test
    void partialConfigurationsFailWithOnlyMissingEnvironmentVariableNames() {
        assertPartialFailure(
                properties -> properties.setUsername("  "),
                BootstrapAdminRunner.USERNAME_ENV,
                List.of(
                        BootstrapAdminRunner.EMAIL_ENV,
                        BootstrapAdminRunner.PASSWORD_ENV,
                        BootstrapAdminRunner.FULL_NAME_ENV
                )
        );
        assertPartialFailure(
                properties -> properties.setEmail(""),
                BootstrapAdminRunner.EMAIL_ENV,
                List.of(
                        BootstrapAdminRunner.USERNAME_ENV,
                        BootstrapAdminRunner.PASSWORD_ENV,
                        BootstrapAdminRunner.FULL_NAME_ENV
                )
        );
        assertPartialFailure(
                properties -> properties.setPassword("\t "),
                BootstrapAdminRunner.PASSWORD_ENV,
                List.of(
                        BootstrapAdminRunner.USERNAME_ENV,
                        BootstrapAdminRunner.EMAIL_ENV,
                        BootstrapAdminRunner.FULL_NAME_ENV
                )
        );
        assertPartialFailure(
                properties -> properties.setFullName("  "),
                BootstrapAdminRunner.FULL_NAME_ENV,
                List.of(
                        BootstrapAdminRunner.USERNAME_ENV,
                        BootstrapAdminRunner.EMAIL_ENV,
                        BootstrapAdminRunner.PASSWORD_ENV
                )
        );
    }

    @Test
    void completeConfigurationDelegatesToService() {
        BootstrapAdminProperties properties = configuredProperties();
        BootstrapAdminService service = mock(BootstrapAdminService.class);
        BootstrapAdminRunner runner = new BootstrapAdminRunner(properties, service);

        runner.run(mock(ApplicationArguments.class));

        verify(service).bootstrapAdmin(same(properties));
        verifyNoMoreInteractions(service);
    }

    private static void assertPartialFailure(
            Consumer<BootstrapAdminProperties> makePartial,
            String expectedMissingEnvironmentVariable,
            List<String> otherEnvironmentVariables) {

        BootstrapAdminProperties properties = configuredProperties();
        makePartial.accept(properties);

        UserRepository userRepository = mock(UserRepository.class);
        BCryptPasswordEncoder passwordEncoder = mock(BCryptPasswordEncoder.class);
        BootstrapAdminService service =
                new BootstrapAdminService(userRepository, passwordEncoder);
        BootstrapAdminRunner runner = new BootstrapAdminRunner(properties, service);

        try (LogCapture logs = new LogCapture()) {
            assertThatThrownBy(() -> runner.run(mock(ApplicationArguments.class)))
                    .isInstanceOf(IllegalStateException.class)
                    .satisfies(exception -> {
                        String message = exception.getMessage();

                        assertThat(message)
                                .contains("Bootstrap admin configuration is incomplete")
                                .contains(expectedMissingEnvironmentVariable)
                                .doesNotContain(otherEnvironmentVariables)
                                .doesNotContain(
                                        CONFIGURED_USERNAME,
                                        CONFIGURED_EMAIL,
                                        CONFIGURED_PASSWORD,
                                        CONFIGURED_FULL_NAME
                                );
                        assertThat(exception.getCause()).isNull();
                    });

            assertThat(logs.allMessages())
                    .doesNotContain(
                            CONFIGURED_USERNAME,
                            CONFIGURED_EMAIL,
                            CONFIGURED_PASSWORD,
                            CONFIGURED_FULL_NAME
                    );
        }

        verifyNoInteractions(userRepository, passwordEncoder);
    }

    private static BootstrapAdminProperties configuredProperties() {
        BootstrapAdminProperties properties = new BootstrapAdminProperties();
        properties.setUsername(CONFIGURED_USERNAME);
        properties.setEmail(CONFIGURED_EMAIL);
        properties.setPassword(CONFIGURED_PASSWORD);
        properties.setFullName(CONFIGURED_FULL_NAME);
        return properties;
    }

    private static BootstrapAdminProperties whitespaceProperties() {
        BootstrapAdminProperties properties = new BootstrapAdminProperties();
        properties.setUsername("   ");
        properties.setEmail("\t");
        properties.setPassword(" \n ");
        properties.setFullName("\t  ");
        return properties;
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
