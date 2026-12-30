package com.ayman.inventorymanagementsystem.security;

import com.ayman.inventorymanagementsystem.config.AppJwtProperties;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;

import java.text.ParseException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

public final class JwtTestSupport {

    public static final Instant NOW = Instant.parse("2026-12-20T12:00:00Z");
    public static final Clock FIXED_CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    public static final Duration ACCESS_TTL = Duration.ofMinutes(30);
    public static final byte[] SECRET_BYTES = createSecretBytes(64);
    public static final String ENCODED_SECRET =
            Base64.getEncoder().encodeToString(SECRET_BYTES);
    public static final String ISSUER = "inventory-management-system-test";
    public static final String SUBJECT = "42";
    public static final String USERNAME = "alice.admin";
    public static final String ROLE = "MANAGER";
    public static final String JWT_ID = "8f14e45f-ea6b-4c1e-9f0a-123456789abc";

    private JwtTestSupport() {
    }

    public static AppJwtProperties properties() {
        AppJwtProperties properties = new AppJwtProperties();
        properties.setSecret(ENCODED_SECRET);
        properties.setIssuer(ISSUER);
        properties.setAccessTtl(ACCESS_TTL);
        properties.afterPropertiesSet();
        return properties;
    }

    public static JwtTokenValidator validator() {
        return new JwtTokenValidator(properties(), FIXED_CLOCK);
    }

    public static JwtTokenValidator validator(Clock clock) {
        return new JwtTokenValidator(properties(), clock);
    }

    public static Map<String, Object> baseClaims(Instant issuedAt, Instant expiresAt) {
        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("sub", SUBJECT);
        claims.put("username", USERNAME);
        claims.put("role", ROLE);
        claims.put("iss", ISSUER);
        claims.put("iat", issuedAt.getEpochSecond());
        claims.put("exp", expiresAt.getEpochSecond());
        claims.put("jti", JWT_ID);
        return claims;
    }

    public static Map<String, Object> validClaims() {
        return baseClaims(NOW.minusSeconds(60), NOW.plus(ACCESS_TTL));
    }

    public static String validToken() {
        return token(validClaims());
    }

    public static String token(Map<String, Object> claims) {
        return sign(JWSAlgorithm.HS256, SECRET_BYTES, claims);
    }

    public static String sign(
            JWSAlgorithm algorithm,
            byte[] secret,
            Map<String, Object> claims) {

        try {
            SignedJWT signedJwt = new SignedJWT(
                    new JWSHeader.Builder(algorithm)
                            .type(JOSEObjectType.JWT)
                            .build(),
                    JWTClaimsSet.parse(claims)
            );
            signedJwt.sign(new MACSigner(secret));
            return signedJwt.serialize();
        } catch (ParseException | JOSEException ex) {
            throw new IllegalStateException(ex);
        }
    }

    public static String plainToken(Map<String, Object> claims) {
        try {
            return new PlainJWT(JWTClaimsSet.parse(claims)).serialize();
        } catch (ParseException ex) {
            throw new IllegalStateException(ex);
        }
    }

    public static byte[] differentSecret() {
        byte[] differentSecret = SECRET_BYTES.clone();
        differentSecret[0] ^= 0x55;
        return differentSecret;
    }

    private static byte[] createSecretBytes(int length) {
        byte[] bytes = new byte[length];
        for (int i = 0; i < length; i++) {
            bytes[i] = (byte) ((i * 11) + 5);
        }
        return bytes;
    }
}
