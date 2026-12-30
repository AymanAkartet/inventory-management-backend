package com.ayman.inventorymanagementsystem.security;

import com.ayman.inventorymanagementsystem.config.AppJwtProperties;
import com.ayman.inventorymanagementsystem.entity.AppUser;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSSigner;
import com.nimbusds.jose.KeyLengthException;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.UUID;

@Service
public class JwtTokenService {

    private static final int MIN_SECRET_BYTES = 32;
    private static final String INVALID_CONFIGURATION_MESSAGE =
            "JWT signing configuration is invalid";
    private static final String INVALID_USER_MESSAGE =
            "Valid persisted user is required for token generation";
    private static final String TOKEN_GENERATION_FAILED_MESSAGE =
            "Access token could not be generated";

    private final JWSSigner signer;
    private final String issuer;
    private final Duration accessTtl;
    private final Clock clock;

    @Autowired
    public JwtTokenService(AppJwtProperties properties) {
        this(properties, Clock.systemUTC());
    }

    JwtTokenService(AppJwtProperties properties, Clock clock) {
        if (properties == null || clock == null) {
            throw new IllegalStateException(INVALID_CONFIGURATION_MESSAGE);
        }

        byte[] secretBytes = properties.getSecretBytes();
        String configuredIssuer = properties.getIssuer();
        Duration configuredAccessTtl = properties.getAccessTtl();

        if (secretBytes == null
                || secretBytes.length < MIN_SECRET_BYTES
                || configuredIssuer == null
                || configuredIssuer.isBlank()
                || configuredAccessTtl == null
                || configuredAccessTtl.isZero()
                || configuredAccessTtl.isNegative()) {
            throw new IllegalStateException(INVALID_CONFIGURATION_MESSAGE);
        }

        try {
            this.signer = new MACSigner(secretBytes);
        } catch (KeyLengthException ex) {
            throw new IllegalStateException(INVALID_CONFIGURATION_MESSAGE);
        }

        this.issuer = configuredIssuer;
        this.accessTtl = configuredAccessTtl;
        this.clock = clock;
    }

    public GeneratedToken generateToken(AppUser user) {
        validateUser(user);

        String normalizedUsername =
                AuthIdentifierNormalizer.normalizeUsername(user.getUsername());
        Instant issuedAt = Instant.now(clock).truncatedTo(ChronoUnit.SECONDS);
        Instant expiresAt;
        try {
            expiresAt = issuedAt.plus(accessTtl);
        } catch (DateTimeException | ArithmeticException ex) {
            throw new IllegalStateException(INVALID_CONFIGURATION_MESSAGE);
        }

        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject(user.getId().toString())
                .claim("username", normalizedUsername)
                .claim("role", user.getRole().name())
                .issuer(issuer)
                .issueTime(Date.from(issuedAt))
                .expirationTime(Date.from(expiresAt))
                .jwtID(UUID.randomUUID().toString())
                .build();

        JWSHeader header = new JWSHeader.Builder(JWSAlgorithm.HS256)
                .type(JOSEObjectType.JWT)
                .build();

        SignedJWT signedJwt = new SignedJWT(header, claims);
        try {
            signedJwt.sign(signer);
        } catch (JOSEException ex) {
            throw new IllegalStateException(TOKEN_GENERATION_FAILED_MESSAGE);
        }

        return new GeneratedToken(signedJwt.serialize(), expiresAt);
    }

    private static void validateUser(AppUser user) {
        if (user == null
                || user.getId() == null
                || user.getId() <= 0
                || user.getUsername() == null
                || user.getUsername().isBlank()
                || user.getRole() == null) {
            throw new IllegalArgumentException(INVALID_USER_MESSAGE);
        }
    }

    public record GeneratedToken(String token, Instant expiresAt) {

        public GeneratedToken {
            if (token == null || token.isBlank() || expiresAt == null) {
                throw new IllegalArgumentException("Generated token details are invalid");
            }
        }

        @Override
        public String toString() {
            return "GeneratedToken{" +
                    "token=REDACTED" +
                    ", expiresAt=" + expiresAt +
                    '}';
        }
    }
}
