package com.ayman.inventorymanagementsystem.security;

import com.ayman.inventorymanagementsystem.exception.InvalidPasswordException;

import java.nio.charset.StandardCharsets;

public final class PasswordPolicy {

    private static final int MIN_BYTES = 8;
    private static final int MAX_BYTES = 72;

    private PasswordPolicy() {
    }

    public static void validate(String rawPassword) {
        if (rawPassword == null) {
            throw new InvalidPasswordException();
        }

        int byteLength = rawPassword.getBytes(StandardCharsets.UTF_8).length;
        if (byteLength < MIN_BYTES || byteLength > MAX_BYTES) {
            throw new InvalidPasswordException();
        }
    }
}
