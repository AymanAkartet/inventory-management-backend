package com.ayman.inventorymanagementsystem.service;

import com.ayman.inventorymanagementsystem.dto.LoginRequest;
import com.ayman.inventorymanagementsystem.dto.LoginResponse;
import com.ayman.inventorymanagementsystem.entity.AppUser;
import com.ayman.inventorymanagementsystem.entity.Language;
import com.ayman.inventorymanagementsystem.entity.RegionalSettings;
import com.ayman.inventorymanagementsystem.entity.Role;
import com.ayman.inventorymanagementsystem.entity.UserPreference;
import com.ayman.inventorymanagementsystem.exception.InvalidPasswordException;
import com.ayman.inventorymanagementsystem.repository.RegionalSettingsRepository;
import com.ayman.inventorymanagementsystem.repository.UserPreferenceRepository;
import com.ayman.inventorymanagementsystem.repository.UserRepository;
import com.ayman.inventorymanagementsystem.security.AuthIdentifierNormalizer;
import com.ayman.inventorymanagementsystem.security.AuthenticatedUser;
import com.ayman.inventorymanagementsystem.security.JwtTokenService;
import com.ayman.inventorymanagementsystem.security.PasswordPolicy;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

@Service
public class AuthenticationService {

    private static final String UNAUTHORIZED_MESSAGE = "Unauthorized";
    private static final String TOKEN_TYPE = "Bearer";
    private static final short REGIONAL_SETTINGS_ID = 1;
    private static final String COMPANY_DEFAULT_LANGUAGE_MISSING_MESSAGE =
            "Company default language is not configured";

    private final UserRepository userRepository;
    private final BCryptPasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;
    private final UserPreferenceRepository userPreferenceRepository;
    private final RegionalSettingsRepository regionalSettingsRepository;

    public AuthenticationService(
            UserRepository userRepository,
            BCryptPasswordEncoder passwordEncoder,
            JwtTokenService jwtTokenService,
            UserPreferenceRepository userPreferenceRepository,
            RegionalSettingsRepository regionalSettingsRepository) {

        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenService = jwtTokenService;
        this.userPreferenceRepository = userPreferenceRepository;
        this.regionalSettingsRepository = regionalSettingsRepository;
    }

    public LoginResponse login(LoginRequest request) {
        if (request == null) {
            throw unauthorized();
        }

        String identifier = request.getIdentifier();
        String rawPassword = request.getPassword();

        if (identifier == null || identifier.isBlank() || rawPassword == null) {
            throw unauthorized();
        }

        try {
            PasswordPolicy.validate(rawPassword);
        } catch (InvalidPasswordException ex) {
            throw unauthorized();
        }

        String normalizedIdentifier =
                AuthIdentifierNormalizer.normalizeUsername(identifier);
        Optional<AppUser> account = normalizedIdentifier.contains("@")
                ? userRepository.findByEmail(normalizedIdentifier)
                : userRepository.findByUsername(normalizedIdentifier);

        if (account.isEmpty()) {
            throw unauthorized();
        }

        AppUser user = account.get();

        if (!Boolean.TRUE.equals(user.getEnabled())
                || user.getId() == null
                || user.getId() <= 0
                || user.getUsername() == null
                || user.getUsername().isBlank()
                || user.getRole() == null) {
            throw unauthorized();
        }

        String passwordHash = user.getPasswordHash();
        if (passwordHash == null
                || passwordHash.isBlank()
                || !passwordEncoder.matches(rawPassword, passwordHash)) {
            throw unauthorized();
        }

        String normalizedUsername =
                AuthIdentifierNormalizer.normalizeUsername(user.getUsername());

        LoginResponse.UserSummary userSummary = buildUserSummary(
                user.getId(),
                normalizedUsername,
                user.getRole()
        );
        JwtTokenService.GeneratedToken generatedToken =
                jwtTokenService.generateToken(user);

        return new LoginResponse(
                generatedToken.token(),
                TOKEN_TYPE,
                generatedToken.expiresAt(),
                userSummary
        );
    }

    public LoginResponse.UserSummary currentUser(AuthenticatedUser principal) {
        if (principal == null) {
            throw unauthorized();
        }

        return buildUserSummary(
                principal.id(),
                principal.username(),
                principal.role()
        );
    }

    private LoginResponse.UserSummary buildUserSummary(
            Long userId,
            String username,
            Role role) {

        RegionalSettings regionalSettings = regionalSettingsRepository
                .findById(REGIONAL_SETTINGS_ID)
                .orElseThrow(AuthenticationService::companyDefaultLanguageMissing);
        Language companyDefaultLanguage = regionalSettings.getLanguage();

        if (companyDefaultLanguage == null) {
            throw companyDefaultLanguageMissing();
        }

        Language effectiveLanguage = userPreferenceRepository
                .findForUser(userId)
                .map(UserPreference::getLanguage)
                .orElse(companyDefaultLanguage);

        return new LoginResponse.UserSummary(
                userId,
                username,
                role,
                effectiveLanguage,
                companyDefaultLanguage,
                effectiveLanguage.getDirection()
        );
    }

    private static ResponseStatusException companyDefaultLanguageMissing() {
        return new ResponseStatusException(
                HttpStatus.INTERNAL_SERVER_ERROR,
                COMPANY_DEFAULT_LANGUAGE_MISSING_MESSAGE
        );
    }

    private static ResponseStatusException unauthorized() {
        return new ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                UNAUTHORIZED_MESSAGE
        );
    }
}
