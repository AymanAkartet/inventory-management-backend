package com.ayman.inventorymanagementsystem.service;

import com.ayman.inventorymanagementsystem.config.AppSecurityProperties;
import com.ayman.inventorymanagementsystem.dto.RegistrationRequest;
import com.ayman.inventorymanagementsystem.dto.RegistrationResponse;
import com.ayman.inventorymanagementsystem.entity.AppUser;
import com.ayman.inventorymanagementsystem.entity.Role;
import com.ayman.inventorymanagementsystem.repository.UserRepository;
import com.ayman.inventorymanagementsystem.security.AuthIdentifierNormalizer;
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

@Service
public class RegistrationService {

    private static final String REGISTRATION_DISABLED_MESSAGE = "Registration is disabled";
    private static final String REQUIRED_FIELDS_MESSAGE =
            "Required registration fields are missing";
    private static final String DUPLICATE_MESSAGE = "Username or email already exists";

    private final UserRepository userRepository;
    private final BCryptPasswordEncoder passwordEncoder;
    private final AppSecurityProperties securityProperties;
    private final Clock clock;

    @Autowired
    public RegistrationService(
            UserRepository userRepository,
            BCryptPasswordEncoder passwordEncoder,
            AppSecurityProperties securityProperties,
            Clock clock) {

        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.securityProperties = securityProperties;
        this.clock = clock;
    }

    public RegistrationService(
            UserRepository userRepository,
            BCryptPasswordEncoder passwordEncoder,
            AppSecurityProperties securityProperties) {

        this(
                userRepository,
                passwordEncoder,
                securityProperties,
                Clock.systemDefaultZone()
        );
    }

    @Transactional
    public RegistrationResponse register(RegistrationRequest request) {
        if (!securityProperties.isRegistrationEnabled()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    REGISTRATION_DISABLED_MESSAGE
            );
        }

        validateRequiredFields(request);

        String rawPassword = request.getPassword();
        PasswordPolicy.validate(rawPassword);

        String normalizedUsername =
                AuthIdentifierNormalizer.normalizeUsername(request.getUsername());
        String normalizedEmail =
                AuthIdentifierNormalizer.normalizeEmail(request.getEmail());

        if (userRepository.existsByUsername(normalizedUsername)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, DUPLICATE_MESSAGE);
        }

        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, DUPLICATE_MESSAGE);
        }

        AppUser account = new AppUser();
        account.setUsername(normalizedUsername);
        account.setEmail(normalizedEmail);
        account.setPasswordHash(passwordEncoder.encode(rawPassword));
        account.setFullName(request.getFullName());
        account.setRole(Role.VIEWER);
        account.setEnabled(Boolean.TRUE);
        account.setCreatedAt(LocalDateTime.now(clock));
        account.setBootstrapKey(null);

        AppUser savedAccount;
        try {
            savedAccount = userRepository.saveAndFlush(account);
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, DUPLICATE_MESSAGE);
        }

        return new RegistrationResponse(
                savedAccount.getId(),
                savedAccount.getUsername(),
                savedAccount.getRole()
        );
    }

    private static void validateRequiredFields(RegistrationRequest request) {
        if (request == null
                || isBlank(request.getUsername())
                || isBlank(request.getEmail())
                || request.getPassword() == null
                || isBlank(request.getFullName())) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    REQUIRED_FIELDS_MESSAGE
            );
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
