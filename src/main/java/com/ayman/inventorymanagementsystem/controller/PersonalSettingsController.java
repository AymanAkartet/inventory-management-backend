package com.ayman.inventorymanagementsystem.controller;

import com.ayman.inventorymanagementsystem.dto.ChangePasswordRequest;
import com.ayman.inventorymanagementsystem.dto.PersonalRegionalPreferencesRequest;
import com.ayman.inventorymanagementsystem.dto.PersonalRegionalPreferencesResponse;
import com.ayman.inventorymanagementsystem.dto.UpdateProfileRequest;
import com.ayman.inventorymanagementsystem.dto.UserResponse;
import com.ayman.inventorymanagementsystem.security.AuthenticatedUser;
import com.ayman.inventorymanagementsystem.service.PersonalSettingsService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/settings/personal")
public class PersonalSettingsController {

    private final PersonalSettingsService personalSettingsService;

    public PersonalSettingsController(
            PersonalSettingsService personalSettingsService) {

        this.personalSettingsService = personalSettingsService;
    }

    @GetMapping
    public ResponseEntity<UserResponse> getProfile(
            @AuthenticationPrincipal AuthenticatedUser principal) {

        return ResponseEntity.ok(
                personalSettingsService.getProfile(principal)
        );
    }

    @PutMapping("/profile")
    public ResponseEntity<UserResponse> updateProfile(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody UpdateProfileRequest request) {

        return ResponseEntity.ok(
                personalSettingsService.updateProfile(principal, request)
        );
    }

    @PutMapping("/password")
    public ResponseEntity<Void> changePassword(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody ChangePasswordRequest request) {

        personalSettingsService.changePassword(principal, request);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/regional")
    public ResponseEntity<PersonalRegionalPreferencesResponse>
            getRegionalPreferences(
                    @AuthenticationPrincipal AuthenticatedUser principal) {

        return ResponseEntity.ok(
                personalSettingsService.getRegionalPreferences(principal)
        );
    }

    @PutMapping("/regional")
    public ResponseEntity<PersonalRegionalPreferencesResponse>
            updateRegionalPreferences(
                    @AuthenticationPrincipal AuthenticatedUser principal,
                    @Valid @RequestBody
                    PersonalRegionalPreferencesRequest request) {

        return ResponseEntity.ok(
                personalSettingsService.updateRegionalPreferences(
                        principal,
                        request
                )
        );
    }
}
