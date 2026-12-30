package com.ayman.inventorymanagementsystem.security;

import java.util.Locale;
import java.util.Objects;

public final class AuthIdentifierNormalizer {

    private AuthIdentifierNormalizer() {
    }

    public static String normalizeUsername(String username) {
        return normalize(username);
    }

    public static String normalizeEmail(String email) {
        return normalize(email);
    }

    private static String normalize(String value) {
        return Objects.requireNonNull(value, "Identifier must not be null")
                .strip()
                .toLowerCase(Locale.ROOT);
    }
}
