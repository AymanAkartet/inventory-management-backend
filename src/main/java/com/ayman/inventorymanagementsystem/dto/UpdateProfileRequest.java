package com.ayman.inventorymanagementsystem.dto;

import com.ayman.inventorymanagementsystem.security.AuthIdentifierNormalizer;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@JsonIgnoreProperties(ignoreUnknown = true)
public record UpdateProfileRequest(
        @NotBlank(message = "Full name is required")
        @Size(max = 160, message = "Full name is too long")
        String fullName,

        @NotBlank(message = "Email is required")
        @Email(message = "Email must be valid")
        @Size(max = 254, message = "Email is too long")
        String email) {

    public UpdateProfileRequest {
        fullName = fullName == null ? null : fullName.strip();
        email = email == null
                ? null
                : AuthIdentifierNormalizer.normalizeEmail(email);
    }
}
