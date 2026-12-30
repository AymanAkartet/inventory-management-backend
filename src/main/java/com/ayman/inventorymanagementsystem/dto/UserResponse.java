package com.ayman.inventorymanagementsystem.dto;

import com.ayman.inventorymanagementsystem.entity.AppUser;
import com.ayman.inventorymanagementsystem.entity.Role;

import java.time.LocalDateTime;

public record UserResponse(
        Long id,
        String username,
        String email,
        String fullName,
        Role role,
        Boolean enabled,
        LocalDateTime createdAt) {

    public UserResponse {
        if (id == null
                || id <= 0
                || username == null
                || username.isBlank()
                || email == null
                || email.isBlank()
                || fullName == null
                || fullName.isBlank()
                || role == null
                || enabled == null
                || createdAt == null) {
            throw new IllegalArgumentException("User response details are invalid");
        }
    }

    public static UserResponse from(AppUser user) {
        if (user == null) {
            throw new IllegalArgumentException("User response details are invalid");
        }

        return new UserResponse(
                user.getId(),
                user.getUsername(),
                user.getEmail(),
                user.getFullName(),
                user.getRole(),
                user.getEnabled(),
                user.getCreatedAt()
        );
    }
}
