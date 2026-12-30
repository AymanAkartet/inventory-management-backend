package com.ayman.inventorymanagementsystem.bootstrap;

import com.ayman.inventorymanagementsystem.config.BootstrapAdminProperties;
import com.ayman.inventorymanagementsystem.entity.AppUser;
import com.ayman.inventorymanagementsystem.entity.Role;
import com.ayman.inventorymanagementsystem.repository.UserRepository;
import com.ayman.inventorymanagementsystem.security.AuthIdentifierNormalizer;
import com.ayman.inventorymanagementsystem.security.PasswordPolicy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;

@Service
public class BootstrapAdminService {

    static final String BOOTSTRAP_KEY = "bootstrap-admin";

    private final UserRepository userRepository;
    private final BCryptPasswordEncoder passwordEncoder;
    private final Clock clock;

    @Autowired
    public BootstrapAdminService(
            UserRepository userRepository,
            BCryptPasswordEncoder passwordEncoder,
            Clock clock) {

        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    public BootstrapAdminService(
            UserRepository userRepository,
            BCryptPasswordEncoder passwordEncoder) {

        this(userRepository, passwordEncoder, Clock.systemDefaultZone());
    }

    /**
     * Creates or idempotently verifies the bootstrap ADMIN inside one transaction.
     *
     * <p>Uniqueness relies on the database unique constraints for
     * {@code bootstrap_key}, {@code username}, and {@code email}. Mocked unit tests
     * do not prove multi-instance database concurrency; real concurrency verification
     * is deferred until the separately approved database integration phase.</p>
     */
    @Transactional
    public void bootstrapAdmin(BootstrapAdminProperties properties) {
        validateRequiredFields(properties);

        String rawPassword = properties.getPassword();
        PasswordPolicy.validate(rawPassword);

        String normalizedUsername =
                AuthIdentifierNormalizer.normalizeUsername(properties.getUsername());
        String normalizedEmail =
                AuthIdentifierNormalizer.normalizeEmail(properties.getEmail());

        Optional<AppUser> markerAccount =
                userRepository.findByBootstrapKey(BOOTSTRAP_KEY);
        Optional<AppUser> usernameAccount =
                userRepository.findByUsername(normalizedUsername);
        Optional<AppUser> emailAccount =
                userRepository.findByEmail(normalizedEmail);

        if (usernameAccount.isPresent()
                && emailAccount.isPresent()
                && !sameAccount(usernameAccount.get(), emailAccount.get())) {

            throw new IllegalStateException(
                    "Bootstrap admin username and email belong to different accounts");
        }

        if (markerAccount.isPresent()) {
            AppUser existingMarkerAccount = markerAccount.get();

            if (!isMatchingBootstrapAdmin(
                    existingMarkerAccount,
                    normalizedUsername,
                    normalizedEmail)) {

                throw new IllegalStateException(
                        "Existing bootstrap admin account does not match "
                                + "the configured bootstrap admin");
            }

            if ((usernameAccount.isPresent()
                    && !sameAccount(existingMarkerAccount, usernameAccount.get()))
                    || (emailAccount.isPresent()
                    && !sameAccount(existingMarkerAccount, emailAccount.get()))) {

                throw new IllegalStateException(
                        "Bootstrap admin identifiers conflict with existing accounts");
            }

            return;
        }

        if (usernameAccount.isPresent() || emailAccount.isPresent()) {
            throw new IllegalStateException(
                    "A user account already exists for the configured bootstrap admin");
        }

        AppUser bootstrapAdmin = new AppUser();
        bootstrapAdmin.setUsername(normalizedUsername);
        bootstrapAdmin.setEmail(normalizedEmail);
        bootstrapAdmin.setPasswordHash(passwordEncoder.encode(rawPassword));
        bootstrapAdmin.setFullName(properties.getFullName());
        bootstrapAdmin.setRole(Role.ADMIN);
        bootstrapAdmin.setEnabled(Boolean.TRUE);
        bootstrapAdmin.setCreatedAt(LocalDateTime.now(clock));
        bootstrapAdmin.setBootstrapKey(BOOTSTRAP_KEY);

        try {
            userRepository.saveAndFlush(bootstrapAdmin);
        } catch (DataIntegrityViolationException ex) {
            throw new IllegalStateException(
                    "Bootstrap admin account could not be created safely");
        }
    }

    private static boolean isMatchingBootstrapAdmin(
            AppUser existingAccount,
            String normalizedUsername,
            String normalizedEmail) {

        return Role.ADMIN.equals(existingAccount.getRole())
                && Boolean.TRUE.equals(existingAccount.getEnabled())
                && normalizedUsername.equals(existingAccount.getUsername())
                && normalizedEmail.equals(existingAccount.getEmail());
    }

    private static boolean sameAccount(AppUser first, AppUser second) {
        if (first == second) {
            return true;
        }

        return first.getId() != null && first.getId().equals(second.getId());
    }

    private static void validateRequiredFields(BootstrapAdminProperties properties) {
        if (properties == null
                || isBlank(properties.getUsername())
                || isBlank(properties.getEmail())
                || isBlank(properties.getPassword())
                || isBlank(properties.getFullName())) {

            throw new IllegalStateException("Bootstrap admin configuration is incomplete");
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
