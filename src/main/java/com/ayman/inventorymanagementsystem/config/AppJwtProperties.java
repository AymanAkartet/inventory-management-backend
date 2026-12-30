package com.ayman.inventorymanagementsystem.config;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.Base64;

@ConfigurationProperties(prefix = "app.jwt")
public class AppJwtProperties implements InitializingBean {

    private static final int MIN_SECRET_BYTES = 32;

    private String secret;
    private String issuer;
    private Duration accessTtl;
    private byte[] secretBytes;

    public void setSecret(String secret) {
        this.secret = secret;
    }

    public void setIssuer(String issuer) {
        this.issuer = issuer;
    }

    public void setAccessTtl(Duration accessTtl) {
        this.accessTtl = accessTtl;
    }

    public byte[] getSecretBytes() {
        return secretBytes == null ? null : secretBytes.clone();
    }

    public String getIssuer() {
        return issuer;
    }

    public Duration getAccessTtl() {
        return accessTtl;
    }

    @Override
    public void afterPropertiesSet() {
        String rawSecret = this.secret;
        this.secret = null;

        if (rawSecret == null || rawSecret.isBlank()) {
            throw new IllegalStateException(
                    "APP_JWT_SECRET (app.jwt.secret) must be provided");
        }

        byte[] decodedSecret;
        try {
            decodedSecret = Base64.getDecoder().decode(rawSecret);
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException(
                    "APP_JWT_SECRET (app.jwt.secret) must be valid standard Base64");
        }

        if (decodedSecret.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "APP_JWT_SECRET (app.jwt.secret) must decode to at least 32 bytes");
        }

        if (issuer == null || issuer.isBlank()) {
            throw new IllegalStateException(
                    "APP_JWT_ISSUER (app.jwt.issuer) must not be blank");
        }

        if (accessTtl == null || accessTtl.isZero() || accessTtl.isNegative()) {
            throw new IllegalStateException(
                    "APP_JWT_ACCESS_TTL (app.jwt.access-ttl) must be positive");
        }

        this.secretBytes = decodedSecret;
    }

    @Override
    public String toString() {
        return "AppJwtProperties{" +
                "secret=REDACTED" +
                ", issuer='" + issuer + '\'' +
                ", accessTtl=" + accessTtl +
                '}';
    }
}
