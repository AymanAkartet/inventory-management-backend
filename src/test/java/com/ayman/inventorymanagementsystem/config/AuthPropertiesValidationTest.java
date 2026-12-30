package com.ayman.inventorymanagementsystem.config;

import com.ayman.inventorymanagementsystem.InventoryManagementSystemApplication;
import com.ayman.inventorymanagementsystem.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.assertj.AssertableApplicationContext;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class AuthPropertiesValidationTest {

    private static final String TEST_ISSUER = "test-issuer";
    private static final String TEST_ACCESS_TTL = "60m";
    private static final String TEST_BOOTSTRAP_PASSWORD =
            "test-only-bootstrap-password-123!";

    private static final byte[] VALID_SECRET_BYTES = repeatedBytes(32);
    private static final String VALID_SECRET =
            Base64.getEncoder().encodeToString(VALID_SECRET_BYTES);
    private static final String URL_SAFE_SECRET =
            Base64.getUrlEncoder().withoutPadding().encodeToString(VALID_SECRET_BYTES);
    private static final String THIRTY_ONE_BYTE_SECRET =
            Base64.getEncoder().encodeToString(repeatedBytes(31));
    private static final String MALFORMED_SECRET = "not-standard-base64!secret";

    @Test
    void applicationScansConfigurationProperties() {
        assertThat(InventoryManagementSystemApplication.class
                .isAnnotationPresent(ConfigurationPropertiesScan.class)).isTrue();
    }

    @Test
    void rejectsMissingJwtSecret() {
        jwtRunner(
                "app.jwt.issuer=" + TEST_ISSUER,
                "app.jwt.access-ttl=" + TEST_ACCESS_TTL
        ).run(context -> assertFailureDiagnostics(context, "APP_JWT_SECRET"));
    }

    @Test
    void rejectsBlankJwtSecret() {
        jwtRunner(
                "app.jwt.secret=   ",
                "app.jwt.issuer=" + TEST_ISSUER,
                "app.jwt.access-ttl=" + TEST_ACCESS_TTL
        ).run(context -> assertFailureDiagnostics(context, "APP_JWT_SECRET"));
    }

    @Test
    void rejectsMalformedJwtSecretWithoutRevealingIt() {
        jwtRunner(
                "app.jwt.secret=" + MALFORMED_SECRET,
                "app.jwt.issuer=" + TEST_ISSUER,
                "app.jwt.access-ttl=" + TEST_ACCESS_TTL
        ).run(context -> assertFailureDiagnostics(
                context, "APP_JWT_SECRET", MALFORMED_SECRET));
    }

    @Test
    void rejectsUrlSafeBase64JwtSecretWithoutRevealingIt() {
        jwtRunner(
                "app.jwt.secret=" + URL_SAFE_SECRET,
                "app.jwt.issuer=" + TEST_ISSUER,
                "app.jwt.access-ttl=" + TEST_ACCESS_TTL
        ).run(context -> assertFailureDiagnostics(
                context, "APP_JWT_SECRET", URL_SAFE_SECRET));
    }

    @Test
    void rejectsThirtyOneByteJwtSecretWithoutRevealingIt() {
        jwtRunner(
                "app.jwt.secret=" + THIRTY_ONE_BYTE_SECRET,
                "app.jwt.issuer=" + TEST_ISSUER,
                "app.jwt.access-ttl=" + TEST_ACCESS_TTL
        ).run(context -> assertFailureDiagnostics(
                context, "APP_JWT_SECRET", THIRTY_ONE_BYTE_SECRET));
    }

    @Test
    void acceptsThirtyTwoByteJwtSecretAndRedactsItInToString() {
        jwtRunner(
                "app.jwt.secret=" + VALID_SECRET,
                "app.jwt.issuer=" + TEST_ISSUER,
                "app.jwt.access-ttl=" + TEST_ACCESS_TTL
        ).run(context -> {
            assertThat(context).hasNotFailed();
            AppJwtProperties properties = context.getBean(AppJwtProperties.class);

            assertThat(properties.getSecretBytes()).isEqualTo(VALID_SECRET_BYTES);
            assertThat(properties.getIssuer()).isEqualTo(TEST_ISSUER);
            assertThat(properties.getAccessTtl()).isEqualTo(Duration.ofMinutes(60));
            assertThat(properties.toString())
                    .contains("secret=REDACTED")
                    .doesNotContain(VALID_SECRET);
        });
    }

    @Test
    void rejectsBlankIssuer() {
        jwtRunner(
                "app.jwt.secret=" + VALID_SECRET,
                "app.jwt.issuer=   ",
                "app.jwt.access-ttl=" + TEST_ACCESS_TTL
        ).run(context -> assertFailureDiagnostics(context, "APP_JWT_ISSUER"));
    }

    @Test
    void rejectsMissingIssuer() {
        jwtRunner(
                "app.jwt.secret=" + VALID_SECRET,
                "app.jwt.access-ttl=" + TEST_ACCESS_TTL
        ).run(context -> assertFailureDiagnostics(context, "APP_JWT_ISSUER"));
    }

    @Test
    void rejectsZeroAccessTtl() {
        jwtRunner(
                "app.jwt.secret=" + VALID_SECRET,
                "app.jwt.issuer=" + TEST_ISSUER,
                "app.jwt.access-ttl=0s"
        ).run(context -> assertFailureDiagnostics(context, "APP_JWT_ACCESS_TTL"));
    }

    @Test
    void rejectsNegativeAccessTtl() {
        jwtRunner(
                "app.jwt.secret=" + VALID_SECRET,
                "app.jwt.issuer=" + TEST_ISSUER,
                "app.jwt.access-ttl=-5s"
        ).run(context -> assertFailureDiagnostics(context, "APP_JWT_ACCESS_TTL"));
    }

    @Test
    void rejectsMissingAccessTtl() {
        jwtRunner(
                "app.jwt.secret=" + VALID_SECRET,
                "app.jwt.issuer=" + TEST_ISSUER
        ).run(context -> assertFailureDiagnostics(context, "APP_JWT_ACCESS_TTL"));
    }

    @Test
    void registrationIsDisabledByDefault() {
        securityRunner().run(context -> {
            assertThat(context).hasNotFailed();
            AppSecurityProperties properties = context.getBean(AppSecurityProperties.class);

            assertThat(properties.isRegistrationEnabled()).isFalse();
        });
    }

    @Test
    void registrationIsEnabledOnlyByExplicitConfiguration() {
        securityRunner()
                .withPropertyValues("app.security.registration-enabled=true")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    AppSecurityProperties properties =
                            context.getBean(AppSecurityProperties.class);

                    assertThat(properties.isRegistrationEnabled()).isTrue();
                });
    }

    @Test
    void bootstrapAdminPropertiesDefaultToEmptyAndCreateNoAccount() {
        bootstrapRunner().run(context -> {
            assertThat(context).hasNotFailed();
            BootstrapAdminProperties properties =
                    context.getBean(BootstrapAdminProperties.class);

            assertThat(properties.getUsername()).isEmpty();
            assertThat(properties.getEmail()).isEmpty();
            assertThat(properties.getPassword()).isEmpty();
            assertThat(properties.getFullName()).isEmpty();
            assertThat(context.getBeansOfType(UserRepository.class)).isEmpty();
        });
    }

    @Test
    void bootstrapAdminPasswordIsRedactedFromToString() {
        bootstrapRunner()
                .withPropertyValues(
                        "app.bootstrap-admin.username=admin",
                        "app.bootstrap-admin.email=admin@example.com",
                        "app.bootstrap-admin.password=" + TEST_BOOTSTRAP_PASSWORD,
                        "app.bootstrap-admin.full-name=Initial Admin"
                )
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    BootstrapAdminProperties properties =
                            context.getBean(BootstrapAdminProperties.class);

                    assertThat(properties.getUsername()).isEqualTo("admin");
                    assertThat(properties.getEmail()).isEqualTo("admin@example.com");
                    assertThat(properties.getPassword()).isEqualTo(TEST_BOOTSTRAP_PASSWORD);
                    assertThat(properties.getFullName()).isEqualTo("Initial Admin");
                    assertThat(properties.toString())
                            .contains("password=REDACTED")
                            .doesNotContain(TEST_BOOTSTRAP_PASSWORD);
                    assertThat(context.getBeansOfType(UserRepository.class)).isEmpty();
                });
    }

    private static ApplicationContextRunner jwtRunner(String... properties) {
        return new ApplicationContextRunner()
                .withUserConfiguration(JwtPropertiesConfiguration.class)
                .withPropertyValues(properties);
    }

    private static ApplicationContextRunner securityRunner() {
        return new ApplicationContextRunner()
                .withUserConfiguration(SecurityPropertiesConfiguration.class);
    }

    private static ApplicationContextRunner bootstrapRunner() {
        return new ApplicationContextRunner()
                .withUserConfiguration(BootstrapAdminPropertiesConfiguration.class);
    }

    private static void assertFailureDiagnostics(
            AssertableApplicationContext context,
            String expectedProperty,
            String... sensitiveValues) {

        assertThat(context).hasFailed();
        String diagnostics = failureMessages(context.getStartupFailure());

        assertThat(diagnostics).contains(expectedProperty);
        for (String sensitiveValue : sensitiveValues) {
            assertThat(diagnostics).doesNotContain(sensitiveValue);
        }
    }

    private static String failureMessages(Throwable failure) {
        StringBuilder messages = new StringBuilder();
        Set<Throwable> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        Deque<Throwable> pending = new ArrayDeque<>();
        pending.add(failure);

        while (!pending.isEmpty()) {
            Throwable current = pending.removeFirst();
            if (!visited.add(current)) {
                continue;
            }
            messages.append(current.getClass().getName())
                    .append(": ")
                    .append(current.getMessage())
                    .append('\n');
            if (current.getCause() != null) {
                pending.addLast(current.getCause());
            }
            for (Throwable suppressed : current.getSuppressed()) {
                pending.addLast(suppressed);
            }
        }

        return messages.toString();
    }

    private static byte[] repeatedBytes(int length) {
        byte[] bytes = new byte[length];
        Arrays.fill(bytes, (byte) 0xFB);
        return bytes;
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(AppJwtProperties.class)
    static class JwtPropertiesConfiguration {
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(AppSecurityProperties.class)
    static class SecurityPropertiesConfiguration {
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(BootstrapAdminProperties.class)
    static class BootstrapAdminPropertiesConfiguration {
    }
}
