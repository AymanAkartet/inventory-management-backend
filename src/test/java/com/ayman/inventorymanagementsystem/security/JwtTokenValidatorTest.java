package com.ayman.inventorymanagementsystem.security;

import com.ayman.inventorymanagementsystem.CapturedLogs;
import com.ayman.inventorymanagementsystem.config.AppJwtProperties;
import com.ayman.inventorymanagementsystem.entity.Role;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtTokenValidatorTest {

    private static final String INVALID_TOKEN_MESSAGE = "Invalid access token";
    private static final String INVALID_CONFIGURATION_MESSAGE =
            "JWT validation configuration is invalid";

    private final JwtTokenValidator validator = JwtTestSupport.validator();

    @Test
    void validTokenReturnsMinimalPrincipalFromClaims() {
        AuthenticatedUser principal = validator.validate(JwtTestSupport.validToken());

        assertThat(principal.id()).isEqualTo(42L);
        assertThat(principal.username()).isEqualTo("alice.admin");
        assertThat(principal.role()).isEqualTo(Role.MANAGER);
        assertThat(principal.getName()).isEqualTo("42");
    }

    @Test
    void usernameClaimIsNormalizedWithoutAddingIdentityData() {
        Map<String, Object> claims = JwtTestSupport.validClaims();
        claims.put("username", "  Alice.Admin  ");

        AuthenticatedUser principal = validator.validate(
                JwtTestSupport.token(claims)
        );

        assertThat(principal.username()).isEqualTo("alice.admin");
        assertThat(principal.toString()).doesNotContain(
                JwtTestSupport.ENCODED_SECRET,
                "password",
                "email"
        );
    }

    @Test
    void invalidSignatureIsRejected() {
        String token = JwtTestSupport.sign(
                com.nimbusds.jose.JWSAlgorithm.HS256,
                JwtTestSupport.differentSecret(),
                JwtTestSupport.validClaims()
        );

        assertRejected(token);
    }

    @Test
    void wrongAlgorithmIsRejectedEvenWithValidMacSignature() {
        String token = JwtTestSupport.sign(
                com.nimbusds.jose.JWSAlgorithm.HS384,
                JwtTestSupport.SECRET_BYTES,
                JwtTestSupport.validClaims()
        );

        assertRejected(token);
    }

    @Test
    void unsignedTokenIsRejected() {
        assertRejected(JwtTestSupport.plainToken(JwtTestSupport.validClaims()));
    }

    @Test
    void expiredTokenIsRejected() {
        Instant issuedAt = JwtTestSupport.NOW.minusSeconds(60);
        Instant expiredAt = JwtTestSupport.NOW.minusSeconds(1);

        assertRejected(JwtTestSupport.token(
                JwtTestSupport.baseClaims(issuedAt, expiredAt)
        ));
    }

    @Test
    void futureIssuedAtTokenIsRejected() {
        Instant futureIssuedAt = JwtTestSupport.NOW.plusSeconds(1);
        Instant expiresAt = JwtTestSupport.NOW.plusSeconds(1800);

        assertRejected(JwtTestSupport.token(
                JwtTestSupport.baseClaims(futureIssuedAt, expiresAt)
        ));
    }

    @Test
    void expirationNotAfterIssuedAtIsRejected() {
        Instant issuedAt = JwtTestSupport.NOW.minusSeconds(60);

        assertRejected(JwtTestSupport.token(
                JwtTestSupport.baseClaims(issuedAt, issuedAt)
        ));
    }

    @Test
    void wrongIssuerIsRejected() {
        Map<String, Object> claims = JwtTestSupport.validClaims();
        claims.put("iss", "another-issuer");

        assertRejected(JwtTestSupport.token(claims));
    }

    @Test
    void missingRequiredClaimsAreRejected() {
        for (String claim : List.of(
                "sub",
                "username",
                "role",
                "iss",
                "iat",
                "exp",
                "jti")) {

            Map<String, Object> claims = JwtTestSupport.validClaims();
            claims.remove(claim);

            assertRejected(JwtTestSupport.token(claims));
        }
    }

    @Test
    void invalidSubjectIsRejected() {
        for (String subject : List.of("abc", "0", "-1", "42.0", "")) {
            Map<String, Object> claims = JwtTestSupport.validClaims();
            claims.put("sub", subject);

            assertRejected(JwtTestSupport.token(claims));
        }
    }

    @Test
    void invalidJwtIdIsRejected() {
        for (String jwtId : List.of(
                "not-a-uuid",
                "",
                "8f14e45f-ea6b-4c1e-9f0a-123456789ab")) {

            Map<String, Object> claims = JwtTestSupport.validClaims();
            claims.put("jti", jwtId);

            assertRejected(JwtTestSupport.token(claims));
        }
    }

    @Test
    void invalidRoleIsRejected() {
        for (String role : List.of("SUPERUSER", "manager", "")) {
            Map<String, Object> claims = JwtTestSupport.validClaims();
            claims.put("role", role);

            assertRejected(JwtTestSupport.token(claims));
        }
    }

    @Test
    void malformedTokensAreRejected() {
        for (String token : List.of(
                "not-a-jwt",
                "a.b.c",
                "header.payload",
                "header.payload.signature.extra")) {

            assertRejected(token);
        }

        assertRejected(null);
        assertRejected("");
        assertRejected("   ");
    }

    @Test
    void rejectionsNeverLeakTokensSecretsOrPersonalData() {
        String token = JwtTestSupport.validToken();

        try (CapturedLogs logs = new CapturedLogs()) {
            assertThatThrownBy(() -> validator.validate(token + "tampered"))
                    .isInstanceOf(InvalidTokenException.class)
                    .hasMessage(INVALID_TOKEN_MESSAGE)
                    .satisfies(exception -> {
                        assertThat(exception.getCause()).isNull();
                        assertThat(exception.getSuppressed()).isEmpty();
                        assertThat(exception.getMessage())
                                .doesNotContain(
                                        token,
                                        JwtTestSupport.ENCODED_SECRET,
                                        JwtTestSupport.USERNAME
                                );
                    });

            assertThat(logs.messages()).doesNotContain(
                    token,
                    JwtTestSupport.ENCODED_SECRET
            );
        }
    }

    @Test
    void invalidConfigurationFailsSafelyWithoutLeakingSecret() {
        assertInvalidConfiguration(null);

        AppJwtProperties uninitialized = new AppJwtProperties();
        uninitialized.setSecret(JwtTestSupport.ENCODED_SECRET);
        uninitialized.setIssuer(JwtTestSupport.ISSUER);
        uninitialized.setAccessTtl(Duration.ofMinutes(30));
        assertInvalidConfiguration(uninitialized);

        AppJwtProperties blankIssuer = JwtTestSupport.properties();
        blankIssuer.setIssuer("   ");
        assertInvalidConfiguration(blankIssuer);

        try (CapturedLogs logs = new CapturedLogs()) {
            assertThatThrownBy(() -> new JwtTokenValidator(
                    JwtTestSupport.properties(),
                    null
            ))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage(INVALID_CONFIGURATION_MESSAGE)
                    .satisfies(exception -> {
                        assertThat(exception.getCause()).isNull();
                        assertThat(exception.getMessage())
                                .doesNotContain(JwtTestSupport.ENCODED_SECRET);
                    });

            assertThat(logs.messages())
                    .doesNotContain(JwtTestSupport.ENCODED_SECRET);
        }
    }

    private void assertRejected(String token) {
        try (CapturedLogs logs = new CapturedLogs()) {
            assertThatThrownBy(() -> validator.validate(token))
                    .isInstanceOf(InvalidTokenException.class)
                    .hasMessage(INVALID_TOKEN_MESSAGE)
                    .satisfies(exception -> {
                        assertThat(exception.getCause()).isNull();
                        assertThat(exception.getSuppressed()).isEmpty();
                        assertThat(exception.getMessage())
                                .doesNotContain(JwtTestSupport.ENCODED_SECRET);
                    });

            assertThat(logs.messages())
                    .doesNotContain(JwtTestSupport.ENCODED_SECRET);
        }
    }

    private static void assertInvalidConfiguration(
            AppJwtProperties properties) {

        try (CapturedLogs logs = new CapturedLogs()) {
            assertThatThrownBy(() -> new JwtTokenValidator(
                    properties,
                    JwtTestSupport.FIXED_CLOCK
            ))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage(INVALID_CONFIGURATION_MESSAGE)
                    .satisfies(exception -> {
                        assertThat(exception.getCause()).isNull();
                        assertThat(exception.getMessage())
                                .doesNotContain(JwtTestSupport.ENCODED_SECRET);
                    });

            assertThat(logs.messages())
                    .doesNotContain(JwtTestSupport.ENCODED_SECRET);
        }
    }
}
