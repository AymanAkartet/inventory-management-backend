package com.ayman.inventorymanagementsystem.security;

import com.ayman.inventorymanagementsystem.config.AppJwtProperties;
import com.ayman.inventorymanagementsystem.entity.Role;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import java.text.ParseException;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

public class JwtTokenValidator {

    private static final int MIN_SECRET_BYTES = 32;
    private static final String INVALID_CONFIGURATION_MESSAGE =
            "JWT validation configuration is invalid";

    private final MACVerifier verifier;
    private final String issuer;
    private final Clock clock;

    public JwtTokenValidator(AppJwtProperties properties) {
        this(properties, Clock.systemUTC());
    }

    JwtTokenValidator(AppJwtProperties properties, Clock clock) {
        if (properties == null || clock == null) {
            throw new IllegalStateException(INVALID_CONFIGURATION_MESSAGE);
        }

        byte[] secretBytes = properties.getSecretBytes();
        String configuredIssuer = properties.getIssuer();

        if (secretBytes == null
                || secretBytes.length < MIN_SECRET_BYTES
                || configuredIssuer == null
                || configuredIssuer.isBlank()) {
            throw new IllegalStateException(INVALID_CONFIGURATION_MESSAGE);
        }

        try {
            this.verifier = new MACVerifier(secretBytes);
        } catch (JOSEException ex) {
            throw new IllegalStateException(INVALID_CONFIGURATION_MESSAGE);
        }

        this.issuer = configuredIssuer;
        this.clock = clock;
    }

    public AuthenticatedUser validate(String token) {
        if (token == null || token.isBlank()) {
            throw new InvalidTokenException();
        }

        SignedJWT signedJwt;
        try {
            signedJwt = SignedJWT.parse(token);
        } catch (ParseException ex) {
            throw new InvalidTokenException();
        }

        JWSHeader header = signedJwt.getHeader();
        if (header == null || !JWSAlgorithm.HS256.equals(header.getAlgorithm())) {
            throw new InvalidTokenException();
        }

        try {
            if (!signedJwt.verify(verifier)) {
                throw new InvalidTokenException();
            }
        } catch (JOSEException ex) {
            throw new InvalidTokenException();
        }

        JWTClaimsSet claims;
        try {
            claims = signedJwt.getJWTClaimsSet();
        } catch (ParseException ex) {
            throw new InvalidTokenException();
        }

        Instant now = Instant.now(clock);
        Date expiration = claims.getExpirationTime();
        Date issuedAt = claims.getIssueTime();

        if (expiration == null || issuedAt == null) {
            throw new InvalidTokenException();
        }

        Instant expiresAt = expiration.toInstant();
        Instant issuedAtInstant = issuedAt.toInstant();

        if (!expiresAt.isAfter(issuedAtInstant)
                || !expiresAt.isAfter(now)
                || issuedAtInstant.isAfter(now)) {
            throw new InvalidTokenException();
        }

        if (!issuer.equals(claims.getIssuer())) {
            throw new InvalidTokenException();
        }

        long userId = parseSubject(claims.getSubject());
        validateJwtId(claims.getJWTID());

        String username = readStringClaim(claims, "username");
        String roleName = readStringClaim(claims, "role");

        Role role;
        try {
            role = Role.valueOf(roleName);
        } catch (IllegalArgumentException ex) {
            throw new InvalidTokenException();
        }

        String normalizedUsername;
        try {
            normalizedUsername =
                    AuthIdentifierNormalizer.normalizeUsername(username);
        } catch (RuntimeException ex) {
            throw new InvalidTokenException();
        }

        if (normalizedUsername.isBlank()) {
            throw new InvalidTokenException();
        }

        return new AuthenticatedUser(userId, normalizedUsername, role);
    }

    private static long parseSubject(String subject) {
        if (subject == null) {
            throw new InvalidTokenException();
        }

        long userId;
        try {
            userId = Long.parseLong(subject);
        } catch (NumberFormatException ex) {
            throw new InvalidTokenException();
        }

        if (userId <= 0) {
            throw new InvalidTokenException();
        }

        return userId;
    }

    private static void validateJwtId(String jwtId) {
        if (jwtId == null || jwtId.isBlank()) {
            throw new InvalidTokenException();
        }

        try {
            if (!UUID.fromString(jwtId).toString().equals(jwtId)) {
                throw new InvalidTokenException();
            }
        } catch (IllegalArgumentException ex) {
            throw new InvalidTokenException();
        }
    }

    private static String readStringClaim(JWTClaimsSet claims, String name) {
        String value;
        try {
            value = claims.getStringClaim(name);
        } catch (ParseException ex) {
            throw new InvalidTokenException();
        }

        if (value == null || value.isBlank()) {
            throw new InvalidTokenException();
        }

        return value;
    }
}
