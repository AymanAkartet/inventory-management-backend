package com.ayman.inventorymanagementsystem.service;

import com.ayman.inventorymanagementsystem.dto.ChangePasswordRequest;
import com.ayman.inventorymanagementsystem.dto.PersonalRegionalPreferencesRequest;
import com.ayman.inventorymanagementsystem.dto.PersonalRegionalPreferencesResponse;
import com.ayman.inventorymanagementsystem.dto.UpdateProfileRequest;
import com.ayman.inventorymanagementsystem.dto.UserResponse;
import com.ayman.inventorymanagementsystem.entity.AppUser;
import com.ayman.inventorymanagementsystem.entity.UserPreference;
import com.ayman.inventorymanagementsystem.exception.InvalidPasswordException;
import com.ayman.inventorymanagementsystem.repository.UserPreferenceRepository;
import com.ayman.inventorymanagementsystem.repository.UserRepository;
import com.ayman.inventorymanagementsystem.security.AuthIdentifierNormalizer;
import com.ayman.inventorymanagementsystem.security.AuthenticatedUser;
import com.ayman.inventorymanagementsystem.security.PasswordPolicy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.regex.Pattern;

@Service
public class PersonalSettingsService {

    static final String UNAUTHORIZED_MESSAGE = "Unauthorized";
    static final String EMAIL_CONFLICT_MESSAGE = "Email already exists";
    static final String CURRENT_PASSWORD_INCORRECT_MESSAGE =
            "Current password is incorrect";
    static final String SAME_PASSWORD_MESSAGE =
            "New password must differ from current password";
    private static final String INVALID_PROFILE_MESSAGE =
            "Invalid profile details";
    private static final String INVALID_TIME_ZONE_MESSAGE =
            TimeZoneValidator.INVALID_TIME_ZONE_MESSAGE;
    private static final int MAX_FULL_NAME_LENGTH = 160;
    private static final int MAX_EMAIL_LENGTH = 254;
    private static final int MAX_TIME_ZONE_LENGTH =
            TimeZoneValidator.MAX_LENGTH;
    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    private final UserRepository userRepository;
    private final UserPreferenceRepository userPreferenceRepository;
    private final BCryptPasswordEncoder passwordEncoder;
    private final Clock clock;

    @Autowired
    public PersonalSettingsService(
            UserRepository userRepository,
            UserPreferenceRepository userPreferenceRepository,
            BCryptPasswordEncoder passwordEncoder,
            Clock clock) {

        this.userRepository = userRepository;
        this.userPreferenceRepository = userPreferenceRepository;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    public PersonalSettingsService(
            UserRepository userRepository,
            UserPreferenceRepository userPreferenceRepository,
            BCryptPasswordEncoder passwordEncoder) {

        this(
                userRepository,
                userPreferenceRepository,
                passwordEncoder,
                Clock.systemDefaultZone()
        );
    }

    @Transactional(readOnly = true)
    public UserResponse getProfile(AuthenticatedUser principal) {
        Long userId = requireUserId(principal);
        AppUser user = requireActiveUser(userRepository.findById(userId)
                .orElse(null));

        return UserResponse.from(user);
    }

    @Transactional
    public UserResponse updateProfile(
            AuthenticatedUser principal,
            UpdateProfileRequest request) {

        Long userId = requireUserId(principal);
        String fullName = validateFullName(request);
        String normalizedEmail = validateEmail(request);

        AppUser user = requireActiveUser(
                userRepository.findByIdForUpdate(userId).orElse(null)
        );

        if (!normalizedEmail.equals(user.getEmail())
                && userRepository.existsByEmail(normalizedEmail)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    EMAIL_CONFLICT_MESSAGE
            );
        }

        user.setFullName(fullName);
        user.setEmail(normalizedEmail);

        AppUser savedUser;
        try {
            savedUser = userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    EMAIL_CONFLICT_MESSAGE
            );
        }

        return UserResponse.from(savedUser);
    }

    @Transactional
    public void changePassword(
            AuthenticatedUser principal,
            ChangePasswordRequest request) {

        Long userId = requireUserId(principal);
        validatePasswordChangeRequest(request);

        AppUser user = requireActiveUser(
                userRepository.findByIdForUpdate(userId).orElse(null)
        );

        String currentHash = user.getPasswordHash();
        if (currentHash == null
                || currentHash.isBlank()
                || !passwordEncoder.matches(
                        request.currentPassword(),
                        currentHash)) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    CURRENT_PASSWORD_INCORRECT_MESSAGE
            );
        }

        if (request.newPassword().equals(request.currentPassword())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    SAME_PASSWORD_MESSAGE
            );
        }

        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        userRepository.saveAndFlush(user);
    }

    @Transactional(readOnly = true)
    public PersonalRegionalPreferencesResponse getRegionalPreferences(
            AuthenticatedUser principal) {

        Long userId = requireUserId(principal);
        requireActiveUser(userRepository.findById(userId).orElse(null));

        return userPreferenceRepository.findForUser(userId)
                .map(PersonalRegionalPreferencesResponse::from)
                .orElseGet(PersonalRegionalPreferencesResponse::empty);
    }

    @Transactional
    public PersonalRegionalPreferencesResponse updateRegionalPreferences(
            AuthenticatedUser principal,
            PersonalRegionalPreferencesRequest request) {

        Long userId = requireUserId(principal);
        if (request == null) {
            throw badRequest(INVALID_TIME_ZONE_MESSAGE);
        }

        String normalizedTimeZone = normalizeTimeZone(request.timeZone());
        requireActiveUser(
                userRepository.findByIdForUpdate(userId).orElse(null)
        );

        LocalDateTime updatedAt = LocalDateTime.now(clock);
        userPreferenceRepository.upsertForUser(
                userId,
                request.language() == null ? null : request.language().name(),
                normalizedTimeZone,
                request.dateFormat() == null
                        ? null
                        : request.dateFormat().name(),
                request.numberFormat() == null
                        ? null
                        : request.numberFormat().name(),
                updatedAt
        );

        UserPreference persisted = userPreferenceRepository.findForUser(userId)
                .orElseThrow(() -> new IllegalStateException(
                        "Failed to load updated regional preferences"
                ));

        return PersonalRegionalPreferencesResponse.from(persisted);
    }

    private static Long requireUserId(AuthenticatedUser principal) {
        if (principal == null
                || principal.id() == null
                || principal.id() <= 0) {

            throw unauthorized();
        }

        return principal.id();
    }

    private static AppUser requireActiveUser(AppUser user) {
        if (user == null || !Boolean.TRUE.equals(user.getEnabled())) {
            throw unauthorized();
        }

        return user;
    }

    private static String validateFullName(UpdateProfileRequest request) {
        if (request == null
                || request.fullName() == null
                || request.fullName().isBlank()) {

            throw badRequest(INVALID_PROFILE_MESSAGE);
        }

        String fullName = request.fullName().strip();
        if (fullName.isEmpty() || fullName.length() > MAX_FULL_NAME_LENGTH) {
            throw badRequest(INVALID_PROFILE_MESSAGE);
        }

        return fullName;
    }

    private static String validateEmail(UpdateProfileRequest request) {
        if (request == null
                || request.email() == null
                || request.email().isBlank()) {

            throw badRequest(INVALID_PROFILE_MESSAGE);
        }

        String normalizedEmail =
                AuthIdentifierNormalizer.normalizeEmail(request.email());

        if (normalizedEmail.isEmpty()
                || normalizedEmail.length() > MAX_EMAIL_LENGTH
                || !EMAIL_PATTERN.matcher(normalizedEmail).matches()) {

            throw badRequest(INVALID_PROFILE_MESSAGE);
        }

        return normalizedEmail;
    }

    private static void validatePasswordChangeRequest(
            ChangePasswordRequest request) {

        if (request == null || request.currentPassword() == null) {
            throw badRequest(CURRENT_PASSWORD_INCORRECT_MESSAGE);
        }

        try {
            PasswordPolicy.validate(request.currentPassword());
        } catch (InvalidPasswordException ex) {
            throw badRequest(CURRENT_PASSWORD_INCORRECT_MESSAGE);
        }

        PasswordPolicy.validate(request.newPassword());
    }

    private static String normalizeTimeZone(String timeZone) {
        if (timeZone == null) {
            return null;
        }

        String normalized = timeZone.strip();
        if (normalized.isEmpty()
                || normalized.length() > MAX_TIME_ZONE_LENGTH) {

            throw badRequest(INVALID_TIME_ZONE_MESSAGE);
        }

        if (!TimeZoneValidator.isValid(normalized)) {
            throw badRequest(INVALID_TIME_ZONE_MESSAGE);
        }

        return normalized;
    }

    private static ResponseStatusException unauthorized() {
        return new ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                UNAUTHORIZED_MESSAGE
        );
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
