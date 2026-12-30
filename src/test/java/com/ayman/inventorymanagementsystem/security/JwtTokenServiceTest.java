package com.ayman.inventorymanagementsystem.security;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.ayman.inventorymanagementsystem.config.AppJwtProperties;
import com.ayman.inventorymanagementsystem.entity.AppUser;
import com.ayman.inventorymanagementsystem.entity.Role;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtTokenServiceTest {

    private static final byte[] SECRET_BYTES = createSecretBytes(48);
    private static final String ENCODED_SECRET =
            Base64.getEncoder().encodeToString(SECRET_BYTES);
    private static final String TEST_ISSUER = "inventory-management-system-test";
    private static final Duration ACCESS_TTL = Duration.ofMinutes(30);
    private static final Instant FIXED_INSTANT =
            Instant.parse("2026-12-19T12:34:56Z");
    private static final Clock FIXED_CLOCK =
            Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC);

    private static final String RAW_PASSWORD = "JwtTestPass!123";
    private static final String PASSWORD_HASH =
            "$2a$12$test-password-hash-value";
    private static final String EMAIL = "alice.admin@example.com";
    private static final String FULL_NAME = "Alice Admin";
    private static final String BOOTSTRAP_KEY = "bootstrap-admin";
    private static final Set<String> REQUIRED_CLAIMS = Set.of(
            "sub",
            "username",
            "role",
            "iss",
            "iat",
            "exp",
            "jti"
    );

    @Test
    void tokenSignatureVerifiesWithConfiguredSecretAndNotWithAnotherSecret()
            throws Exception {

        JwtTokenService service = newService(ACCESS_TTL, FIXED_CLOCK);

        try (LogCapture logs = new LogCapture()) {
            JwtTokenService.GeneratedToken generated =
                    service.generateToken(validUser());

            SignedJWT parsed = SignedJWT.parse(generated.token());

            assertThat(parsed.verify(new MACVerifier(SECRET_BYTES))).isTrue();

            byte[] differentSecret = SECRET_BYTES.clone();
            differentSecret[0] ^= 0x55;

            assertThat(parsed.verify(new MACVerifier(differentSecret))).isFalse();
            assertThat(logs.allMessages())
                    .doesNotContain(ENCODED_SECRET, generated.token());
        }
    }

    @Test
    void headerAlgorithmIsExactlyHs256() throws Exception {
        JwtTokenService service = newService(ACCESS_TTL, FIXED_CLOCK);

        SignedJWT parsed = SignedJWT.parse(
                service.generateToken(validUser()).token());
        JWSHeader header = parsed.getHeader();

        assertThat(header.getAlgorithm()).isEqualTo(JWSAlgorithm.HS256);
        assertThat(header.getAlgorithm().getName()).isEqualTo("HS256");
        assertThat(header.getType()).isEqualTo(JOSEObjectType.JWT);
    }

    @Test
    void requiredClaimsArePresentAndCorrect() throws Exception {
        JwtTokenService service = newService(ACCESS_TTL, FIXED_CLOCK);
        AppUser user = validUser();
        user.setRole(Role.STOCK_KEEPER);

        JwtTokenService.GeneratedToken generated = service.generateToken(user);
        JWTClaimsSet claims = SignedJWT.parse(generated.token()).getJWTClaimsSet();

        assertThat(claims.getClaims().keySet())
                .containsExactlyInAnyOrderElementsOf(REQUIRED_CLAIMS);
        assertThat(claims.getSubject()).isEqualTo("42");
        assertThat(claims.getStringClaim("username")).isEqualTo("alice.admin");
        assertThat(claims.getStringClaim("role")).isEqualTo("STOCK_KEEPER");
        assertThat(claims.getIssuer()).isEqualTo(TEST_ISSUER);
        assertThat(claims.getIssueTime().toInstant()).isEqualTo(FIXED_INSTANT);
        assertThat(claims.getExpirationTime().toInstant())
                .isEqualTo(FIXED_INSTANT.plus(ACCESS_TTL));
        assertThat(claims.getJWTID()).isNotBlank();
        assertThat(UUID.fromString(claims.getJWTID()).toString())
                .isEqualTo(claims.getJWTID());
        assertThat(generated.expiresAt())
                .isEqualTo(FIXED_INSTANT.plus(ACCESS_TTL));
        assertThat(generated.expiresAt())
                .isEqualTo(claims.getExpirationTime().toInstant());
    }

    @Test
    void tokenContainsNoProhibitedClaimsOrPersonalData() throws Exception {
        JwtTokenService service = newService(ACCESS_TTL, FIXED_CLOCK);
        AppUser user = validUser();

        JwtTokenService.GeneratedToken generated = service.generateToken(user);
        JWTClaimsSet claims = SignedJWT.parse(generated.token()).getJWTClaimsSet();

        assertThat(claims.getClaims().keySet())
                .containsExactlyInAnyOrderElementsOf(REQUIRED_CLAIMS);
        assertThat(claims.getClaims()).doesNotContainKeys(
                "email",
                "fullName",
                "full_name",
                "password",
                "passwordHash",
                "enabled",
                "bootstrapKey",
                "roles",
                "authorities"
        );
        assertThat(claims.getClaims().values()).allSatisfy(value ->
                assertThat(String.valueOf(value)).doesNotContain(
                        EMAIL,
                        FULL_NAME,
                        RAW_PASSWORD,
                        PASSWORD_HASH,
                        BOOTSTRAP_KEY
                ));
    }

    @Test
    void subjectUsesImmutableDatabaseIdInsteadOfUsernameOrEmail()
            throws Exception {

        JwtTokenService service = newService(ACCESS_TTL, FIXED_CLOCK);
        AppUser user = validUser();
        user.setId(98765L);
        user.setUsername("not-the-subject");
        user.setEmail("different.subject@example.com");

        SignedJWT parsed = SignedJWT.parse(
                service.generateToken(user).token());
        JWTClaimsSet claims = parsed.getJWTClaimsSet();

        assertThat(claims.getSubject()).isEqualTo("98765");
        assertThat(claims.getSubject())
                .isNotEqualTo(user.getUsername())
                .isNotEqualTo(user.getEmail());
    }

    @Test
    void expirationUsesUtcInstantsAndRespectsConfiguredTtl() throws Exception {
        Duration ttl = Duration.ofMinutes(45);
        Clock nonUtcClock = Clock.fixed(FIXED_INSTANT, ZoneOffset.ofHours(5));
        JwtTokenService service = newService(ttl, nonUtcClock);

        JwtTokenService.GeneratedToken generated =
                service.generateToken(validUser());
        JWTClaimsSet claims = SignedJWT.parse(generated.token()).getJWTClaimsSet();

        Instant issuedAt = claims.getIssueTime().toInstant();
        Instant expiresAt = claims.getExpirationTime().toInstant();

        assertThat(issuedAt).isEqualTo(FIXED_INSTANT);
        assertThat(expiresAt).isEqualTo(FIXED_INSTANT.plus(ttl));
        assertThat(Duration.between(issuedAt, expiresAt)).isEqualTo(ttl);
        assertThat(generated.expiresAt()).isEqualTo(expiresAt);
    }

    @Test
    void everyGeneratedTokenHasUniqueJtiAndSerialization() throws Exception {
        JwtTokenService service = newService(ACCESS_TTL, FIXED_CLOCK);
        AppUser user = validUser();
        Set<String> tokenIds = new HashSet<>();
        Set<String> serializedTokens = new HashSet<>();

        for (int i = 0; i < 20; i++) {
            JwtTokenService.GeneratedToken generated =
                    service.generateToken(user);
            JWTClaimsSet claims =
                    SignedJWT.parse(generated.token()).getJWTClaimsSet();
            String jti = claims.getJWTID();

            assertThat(jti).isNotBlank();
            assertThat(UUID.fromString(jti).toString()).isEqualTo(jti);
            assertThat(tokenIds.add(jti)).isTrue();
            assertThat(serializedTokens.add(generated.token())).isTrue();
        }
    }

    @Test
    void differentRolesAreRepresentedByExactRoleNameWithoutExtraAuthorities()
            throws Exception {

        JwtTokenService service = newService(ACCESS_TTL, FIXED_CLOCK);

        for (Role role : Role.values()) {
            AppUser user = validUser();
            user.setRole(role);

            JWTClaimsSet claims = SignedJWT.parse(
                    service.generateToken(user).token()).getJWTClaimsSet();

            assertThat(claims.getStringClaim("role")).isEqualTo(role.name());
            assertThat(claims.getClaims().keySet())
                    .containsExactlyInAnyOrderElementsOf(REQUIRED_CLAIMS);
        }
    }

    @Test
    void invalidUserInputFailsSafelyWithoutLeakingSensitiveValues() {
        JwtTokenService service = newService(ACCESS_TTL, FIXED_CLOCK);

        assertInvalidUser(service, null);

        List<Consumer<AppUser>> invalidUserMutations = new ArrayList<>();
        invalidUserMutations.add(user -> user.setId(null));
        invalidUserMutations.add(user -> user.setId(0L));
        invalidUserMutations.add(user -> user.setId(-1L));
        invalidUserMutations.add(user -> user.setUsername(null));
        invalidUserMutations.add(user -> user.setUsername("   "));
        invalidUserMutations.add(user -> user.setRole(null));

        for (Consumer<AppUser> mutation : invalidUserMutations) {
            AppUser invalidUser = validUser();
            mutation.accept(invalidUser);
            assertInvalidUser(service, invalidUser);
        }
    }

    @Test
    void unavailableOrInvalidConfigurationFailsSafelyWithoutLeakingSecret() {
        assertInvalidConfiguration(null);

        AppJwtProperties uninitialized = new AppJwtProperties();
        uninitialized.setSecret(ENCODED_SECRET);
        uninitialized.setIssuer(TEST_ISSUER);
        uninitialized.setAccessTtl(ACCESS_TTL);
        assertInvalidConfiguration(uninitialized);

        AppJwtProperties blankIssuer = newServiceProperties(ACCESS_TTL);
        blankIssuer.setIssuer("   ");
        assertInvalidConfiguration(blankIssuer);

        AppJwtProperties zeroTtl = newServiceProperties(ACCESS_TTL);
        zeroTtl.setAccessTtl(Duration.ZERO);
        assertInvalidConfiguration(zeroTtl);

        AppJwtProperties negativeTtl = newServiceProperties(ACCESS_TTL);
        negativeTtl.setAccessTtl(Duration.ofSeconds(-1));
        assertInvalidConfiguration(negativeTtl);

        AppJwtProperties nullTtl = newServiceProperties(ACCESS_TTL);
        nullTtl.setAccessTtl(null);
        assertInvalidConfiguration(nullTtl);

        try (LogCapture logs = new LogCapture()) {
            assertThatThrownBy(() ->
                    new JwtTokenService(newServiceProperties(ACCESS_TTL), null))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("JWT signing configuration is invalid")
                    .satisfies(exception -> {
                        assertThat(exception.getCause()).isNull();
                        assertThat(exception.getMessage())
                                .doesNotContain(ENCODED_SECRET);
                    });
            assertThat(logs.allMessages()).doesNotContain(ENCODED_SECRET);
        }
    }

    @Test
    void overflowingAccessTtlFailsSafelyWithoutLeakingSecret() {
        JwtTokenService service = newService(
                Duration.ofSeconds(Long.MAX_VALUE),
                FIXED_CLOCK
        );

        try (LogCapture logs = new LogCapture()) {
            assertThatThrownBy(() -> service.generateToken(validUser()))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("JWT signing configuration is invalid")
                    .satisfies(exception -> {
                        assertThat(exception.getCause()).isNull();
                        assertThat(exception.getMessage())
                                .doesNotContain(ENCODED_SECRET);
                    });
            assertThat(logs.allMessages()).doesNotContain(ENCODED_SECRET);
        }
    }

    @Test
    void noSecretOrGeneratedTokenIsExposedThroughLogsOrToString() {
        JwtTokenService service = newService(ACCESS_TTL, FIXED_CLOCK);

        try (LogCapture logs = new LogCapture()) {
            JwtTokenService.GeneratedToken generated =
                    service.generateToken(validUser());

            assertThat(generated.toString())
                    .contains("token=REDACTED")
                    .doesNotContain(generated.token());
            assertThat(logs.allMessages())
                    .doesNotContain(ENCODED_SECRET, generated.token());
        }
    }

    private static void assertInvalidUser(
            JwtTokenService service,
            AppUser invalidUser) {

        try (LogCapture logs = new LogCapture()) {
            assertThatThrownBy(() -> service.generateToken(invalidUser))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Valid persisted user is required for token generation")
                    .satisfies(exception -> {
                        assertThat(exception.getCause()).isNull();
                        assertThat(exception.getMessage()).doesNotContain(
                                EMAIL,
                                FULL_NAME,
                                RAW_PASSWORD,
                                PASSWORD_HASH,
                                BOOTSTRAP_KEY,
                                ENCODED_SECRET
                        );
                    });
            assertThat(logs.allMessages()).doesNotContain(
                    EMAIL,
                    FULL_NAME,
                    RAW_PASSWORD,
                    PASSWORD_HASH,
                    BOOTSTRAP_KEY,
                    ENCODED_SECRET
            );
        }
    }

    private static void assertInvalidConfiguration(AppJwtProperties properties) {
        try (LogCapture logs = new LogCapture()) {
            assertThatThrownBy(() -> new JwtTokenService(properties, FIXED_CLOCK))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("JWT signing configuration is invalid")
                    .satisfies(exception -> {
                        assertThat(exception.getCause()).isNull();
                        assertThat(exception.getMessage())
                                .doesNotContain(ENCODED_SECRET);
                    });
            assertThat(logs.allMessages()).doesNotContain(ENCODED_SECRET);
        }
    }

    private static JwtTokenService newService(Duration ttl, Clock clock) {
        return new JwtTokenService(newServiceProperties(ttl), clock);
    }

    private static AppJwtProperties newServiceProperties(Duration ttl) {
        AppJwtProperties properties = new AppJwtProperties();
        properties.setSecret(ENCODED_SECRET);
        properties.setIssuer(TEST_ISSUER);
        properties.setAccessTtl(ttl);
        properties.afterPropertiesSet();
        return properties;
    }

    private static AppUser validUser() {
        AppUser user = new AppUser();
        user.setId(42L);
        user.setUsername("  Alice.Admin  ");
        user.setEmail(EMAIL);
        user.setPasswordHash(PASSWORD_HASH);
        user.setFullName(FULL_NAME);
        user.setRole(Role.ADMIN);
        user.setEnabled(true);
        user.setBootstrapKey(BOOTSTRAP_KEY);
        user.setCreatedAt(LocalDateTime.of(2026, 1, 2, 3, 4, 5));
        return user;
    }

    private static byte[] createSecretBytes(int length) {
        byte[] bytes = new byte[length];
        for (int i = 0; i < length; i++) {
            bytes[i] = (byte) ((i * 7) + 3);
        }
        return bytes;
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
