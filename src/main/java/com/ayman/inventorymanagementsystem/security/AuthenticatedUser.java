package com.ayman.inventorymanagementsystem.security;

import com.ayman.inventorymanagementsystem.entity.Role;

import java.security.Principal;

public record AuthenticatedUser(Long id, String username, Role role) implements Principal {

    public AuthenticatedUser {
        if (id == null
                || id <= 0
                || username == null
                || username.isBlank()
                || role == null) {
            throw new IllegalArgumentException("Authenticated user details are invalid");
        }

        username = AuthIdentifierNormalizer.normalizeUsername(username);
    }

    @Override
    public String getName() {
        return id.toString();
    }
}
