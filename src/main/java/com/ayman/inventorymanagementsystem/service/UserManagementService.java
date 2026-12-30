package com.ayman.inventorymanagementsystem.service;

import com.ayman.inventorymanagementsystem.dto.CreateUserRequest;
import com.ayman.inventorymanagementsystem.dto.UpdateUserRequest;
import com.ayman.inventorymanagementsystem.dto.UserResponse;
import com.ayman.inventorymanagementsystem.entity.AppUser;
import com.ayman.inventorymanagementsystem.entity.Role;
import com.ayman.inventorymanagementsystem.exception.ResourceNotFoundException;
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
import java.util.List;

@Service
public class UserManagementService {

    static final String USER_NOT_FOUND_MESSAGE = "User not found";
    static final String DUPLICATE_MESSAGE = "Username or email already exists";
    static final String LAST_ENABLED_ADMIN_MESSAGE =
            "At least one enabled ADMIN must remain";
    private static final String REQUIRED_FIELDS_MESSAGE =
            "Required user fields are missing";

    private final UserRepository userRepository;
    private final BCryptPasswordEncoder passwordEncoder;
    private final Clock clock;

    @Autowired
    public UserManagementService(
            UserRepository userRepository,
            BCryptPasswordEncoder passwordEncoder,
            Clock clock) {

        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    public UserManagementService(
            UserRepository userRepository,
            BCryptPasswordEncoder passwordEncoder) {

        this(userRepository, passwordEncoder, Clock.systemDefaultZone());
    }

    @Transactional(readOnly = true)
    public List<UserResponse> getAllUsers() {
        return userRepository.findAll()
                .stream()
                .map(UserResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public UserResponse getUserById(Long id) {
        if (id == null || id <= 0) {
            throw new ResourceNotFoundException(USER_NOT_FOUND_MESSAGE);
        }

        AppUser user = userRepository.findById(id)
                .orElseThrow(() ->
                        new ResourceNotFoundException(USER_NOT_FOUND_MESSAGE));

        return UserResponse.from(user);
    }

    @Transactional
    public UserResponse createUser(CreateUserRequest request) {
        validateCreateRequest(request);

        String rawPassword = request.getPassword();
        PasswordPolicy.validate(rawPassword);

        String normalizedUsername =
                AuthIdentifierNormalizer.normalizeUsername(request.getUsername());
        String normalizedEmail =
                AuthIdentifierNormalizer.normalizeEmail(request.getEmail());

        if (userRepository.existsByUsername(normalizedUsername)
                || userRepository.existsByEmail(normalizedEmail)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    DUPLICATE_MESSAGE
            );
        }

        AppUser user = new AppUser();
        user.setUsername(normalizedUsername);
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setFullName(request.getFullName());
        user.setRole(request.getRole());
        user.setEnabled(request.getEnabled() == null
                ? Boolean.TRUE
                : request.getEnabled());
        user.setCreatedAt(LocalDateTime.now(clock));
        user.setBootstrapKey(null);

        AppUser savedUser;
        try {
            savedUser = userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    DUPLICATE_MESSAGE
            );
        }

        return UserResponse.from(savedUser);
    }

    @Transactional
    public UserResponse updateUser(Long id, UpdateUserRequest request) {
        validateUpdateRequest(request);

        List<AppUser> enabledAdmins =
                userRepository.findEnabledByRoleForUpdate(Role.ADMIN);
        AppUser target = userRepository.findByIdForUpdate(id)
                .orElseThrow(() ->
                        new ResourceNotFoundException(USER_NOT_FOUND_MESSAGE));

        boolean currentlyEnabledAdmin = isEnabledAdmin(target);
        boolean remainsEnabledAdmin = Role.ADMIN.equals(request.getRole())
                && Boolean.TRUE.equals(request.getEnabled());

        if (currentlyEnabledAdmin
                && !remainsEnabledAdmin
                && enabledAdmins.size() <= 1) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    LAST_ENABLED_ADMIN_MESSAGE
            );
        }

        String normalizedEmail =
                AuthIdentifierNormalizer.normalizeEmail(request.getEmail());

        if (!normalizedEmail.equals(target.getEmail())
                && userRepository.existsByEmail(normalizedEmail)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    DUPLICATE_MESSAGE
            );
        }

        target.setEmail(normalizedEmail);
        target.setFullName(request.getFullName());
        target.setRole(request.getRole());
        target.setEnabled(request.getEnabled());

        AppUser savedUser;
        try {
            savedUser = userRepository.saveAndFlush(target);
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    DUPLICATE_MESSAGE
            );
        }

        return UserResponse.from(savedUser);
    }

    @Transactional
    public void deleteUser(Long id) {
        List<AppUser> enabledAdmins =
                userRepository.findEnabledByRoleForUpdate(Role.ADMIN);
        AppUser target = userRepository.findByIdForUpdate(id)
                .orElseThrow(() ->
                        new ResourceNotFoundException(USER_NOT_FOUND_MESSAGE));

        if (isEnabledAdmin(target) && enabledAdmins.size() <= 1) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    LAST_ENABLED_ADMIN_MESSAGE
            );
        }

        userRepository.delete(target);
        userRepository.flush();
    }

    private static boolean isEnabledAdmin(AppUser user) {
        return Role.ADMIN.equals(user.getRole())
                && Boolean.TRUE.equals(user.getEnabled());
    }

    private static void validateCreateRequest(CreateUserRequest request) {
        if (request == null
                || isBlank(request.getUsername())
                || isBlank(request.getEmail())
                || isBlank(request.getFullName())
                || request.getRole() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    REQUIRED_FIELDS_MESSAGE
            );
        }
        if (request.getPassword() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    REQUIRED_FIELDS_MESSAGE
            );
        }
    }

    private static void validateUpdateRequest(UpdateUserRequest request) {
        if (request == null
                || isBlank(request.getEmail())
                || isBlank(request.getFullName())
                || request.getRole() == null
                || request.getEnabled() == null) {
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
