package com.ayman.inventorymanagementsystem.dto;

import com.ayman.inventorymanagementsystem.entity.Language;
import com.ayman.inventorymanagementsystem.entity.Role;

import java.time.Instant;

public record LoginResponse(
        String accessToken,
        String tokenType,
        Instant expiresAt,
        UserSummary user) {

    public LoginResponse {
        if (accessToken == null
                || accessToken.isBlank()
                || tokenType == null
                || tokenType.isBlank()
                || expiresAt == null
                || user == null) {
            throw new IllegalArgumentException("Login response details are invalid");
        }
    }

    @Override
    public String toString() {
        return "LoginResponse{" +
                "accessToken=REDACTED" +
                ", tokenType='" + tokenType + '\'' +
                ", expiresAt=" + expiresAt +
                ", user=" + user +
                '}';
    }

    public record UserSummary(
            Long id,
            String username,
            Role role,
            Language effectiveLanguage,
            Language companyDefaultLanguage,
            String direction) {

        public UserSummary {
            if (id == null
                    || username == null
                    || username.isBlank()
                    || role == null
                    || effectiveLanguage == null
                    || companyDefaultLanguage == null
                    || direction == null
                    || !effectiveLanguage.getDirection().equals(direction)) {
                throw new IllegalArgumentException("User summary details are invalid");
            }
        }
    }
}
