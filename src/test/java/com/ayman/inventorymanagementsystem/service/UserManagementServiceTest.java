package com.ayman.inventorymanagementsystem.service;

import com.ayman.inventorymanagementsystem.CapturedLogs;
import com.ayman.inventorymanagementsystem.dto.CreateUserRequest;
import com.ayman.inventorymanagementsystem.dto.UpdateUserRequest;
import com.ayman.inventorymanagementsystem.dto.UserResponse;
import com.ayman.inventorymanagementsystem.entity.AppUser;
import com.ayman.inventorymanagementsystem.entity.Role;
import com.ayman.inventorymanagementsystem.exception.InvalidPasswordException;
import com.ayman.inventorymanagementsystem.exception.ResourceNotFoundException;
import com.ayman.inventorymanagementsystem.repository.UserRepository;
import com.ayman.inventorymanagementsystem.security.PasswordConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class UserManagementServiceTest {

    private static final String RAW_PASSWORD = "StrongPass!123";
    private static final LocalDateTime CREATED_AT =
            LocalDateTime.parse("2026-12-20T10:00:00");

    private UserRepository userRepository;
    private BCryptPasswordEncoder passwordEncoder;
    private UserManagementService service;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        passwordEncoder = spy(new PasswordConfig().passwordEncoder());
        service = new UserManagementService(userRepository, passwordEncoder);
    }

    @Test
    void createUserPersistsNormalizedAccountWithEncodedPasswordAndSafeResponse() {
        CreateUserRequest request = createRequest(
                "  New.User  ",
                " New.User@Example.com ",
                RAW_PASSWORD,
                "New User",
                Role.ADMIN,
                null
        );
        when(userRepository.existsByUsername("new.user")).thenReturn(false);
        when(userRepository.existsByEmail("new.user@example.com")).thenReturn(false);
        when(userRepository.saveAndFlush(any(AppUser.class))).thenAnswer(invocation -> {
            AppUser user = invocation.getArgument(0);
            user.setId(77L);
            return user;
        });

        UserResponse response = service.createUser(request);

        ArgumentCaptor<AppUser> captor = ArgumentCaptor.forClass(AppUser.class);
        verify(userRepository).saveAndFlush(captor.capture());
        AppUser saved = captor.getValue();

        assertThat(saved.getUsername()).isEqualTo("new.user");
        assertThat(saved.getEmail()).isEqualTo("new.user@example.com");
        assertThat(saved.getFullName()).isEqualTo("New User");
        assertThat(saved.getRole()).isEqualTo(Role.ADMIN);
        assertThat(saved.getEnabled()).isTrue();
        assertThat(saved.getBootstrapKey()).isNull();
        assertThat(saved.getPasswordHash()).isNotEqualTo(RAW_PASSWORD);
        assertThat(passwordEncoder.matches(RAW_PASSWORD, saved.getPasswordHash())).isTrue();

        assertThat(response.id()).isEqualTo(77L);
        assertThat(response.username()).isEqualTo("new.user");
        assertThat(response.email()).isEqualTo("new.user@example.com");
        assertThat(response.role()).isEqualTo(Role.ADMIN);
        assertThat(response.enabled()).isTrue();
        assertThat(request.toString())
                .contains("password=REDACTED")
                .doesNotContain(RAW_PASSWORD);
        assertThat(response.toString()).doesNotContain(
                RAW_PASSWORD,
                saved.getPasswordHash(),
                "bootstrap-admin"
        );
        clearInvocations(userRepository);
    }

    @Test
    void createUserRejectsDuplicateUsernameOrEmailWithoutSaving() {
        CreateUserRequest request = createRequest(
                "new.user",
                "new.user@example.com",
                RAW_PASSWORD,
                "New User",
                Role.VIEWER,
                true
        );

        when(userRepository.existsByUsername("new.user")).thenReturn(true);
        assertThatThrownBy(() -> service.createUser(request))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(exception -> assertThat(
                        ((ResponseStatusException) exception).getStatusCode().value()
                ).isEqualTo(409));
        verify(userRepository, never()).saveAndFlush(any());

        clearInvocations(userRepository);
        when(userRepository.existsByUsername("new.user")).thenReturn(false);
        when(userRepository.existsByEmail("new.user@example.com")).thenReturn(true);

        assertThatThrownBy(() -> service.createUser(request))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(exception -> assertThat(
                        ((ResponseStatusException) exception).getStatusCode().value()
                ).isEqualTo(409));
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void createUserRejectsInvalidPasswordAndMissingFieldsSafely() {
        CreateUserRequest shortPassword = createRequest(
                "new.user",
                "new.user@example.com",
                "short",
                "New User",
                Role.VIEWER,
                true
        );

        assertThatThrownBy(() -> service.createUser(shortPassword))
                .isInstanceOf(InvalidPasswordException.class);
        verifyNoInteractions(userRepository);

        CreateUserRequest missingRole = createRequest(
                "new.user",
                "new.user@example.com",
                RAW_PASSWORD,
                "New User",
                null,
                true
        );
        assertThatThrownBy(() -> service.createUser(missingRole))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(exception -> assertThat(
                        ((ResponseStatusException) exception).getStatusCode().value()
                ).isEqualTo(400));
        verifyNoInteractions(userRepository);
    }

    @Test
    void createUserTranslatesDatabaseConstraintViolationToSafeConflict() {
        CreateUserRequest request = createRequest(
                "new.user",
                "new.user@example.com",
                RAW_PASSWORD,
                "New User",
                Role.VIEWER,
                true
        );
        when(userRepository.saveAndFlush(any(AppUser.class)))
                .thenThrow(new DataIntegrityViolationException(
                        "sensitive database detail " + RAW_PASSWORD
                ));

        try (CapturedLogs logs = new CapturedLogs()) {
            assertThatThrownBy(() -> service.createUser(request))
                    .isInstanceOf(ResponseStatusException.class)
                    .hasMessageNotContaining(RAW_PASSWORD)
                    .hasMessageNotContaining("sensitive database detail");
            assertThat(logs.messages()).doesNotContain(RAW_PASSWORD);
        }
    }

    @Test
    void updateUserDemotingLastEnabledAdminIsRejectedBeforeMutation() {
        AppUser admin = admin(1L, true);
        when(userRepository.findEnabledByRoleForUpdate(Role.ADMIN))
                .thenReturn(List.of(admin));
        when(userRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(admin));

        UpdateUserRequest request = updateRequest(
                admin.getEmail(),
                "Updated Admin",
                Role.MANAGER,
                true
        );

        assertLastAdminConflict(() -> service.updateUser(1L, request));

        verify(userRepository, never()).saveAndFlush(any());
        assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
        assertThat(admin.getFullName()).isEqualTo("Admin 1");
    }

    @Test
    void updateUserDisablingLastEnabledAdminIsRejectedBeforeMutation() {
        AppUser admin = admin(1L, true);
        when(userRepository.findEnabledByRoleForUpdate(Role.ADMIN))
                .thenReturn(List.of(admin));
        when(userRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(admin));

        UpdateUserRequest request = updateRequest(
                admin.getEmail(),
                "Admin 1",
                Role.ADMIN,
                false
        );

        assertLastAdminConflict(() -> service.updateUser(1L, request));

        verify(userRepository, never()).saveAndFlush(any());
        assertThat(admin.getEnabled()).isTrue();
    }

    @Test
    void deleteUserDeletingLastEnabledAdminIsRejectedBeforeMutation() {
        AppUser admin = admin(1L, true);
        when(userRepository.findEnabledByRoleForUpdate(Role.ADMIN))
                .thenReturn(List.of(admin));
        when(userRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(admin));

        assertLastAdminConflict(() -> service.deleteUser(1L));

        verify(userRepository, never()).delete(any());
        verify(userRepository, never()).flush();
    }

    @Test
    void adminReductionIsAllowedWhenAnotherEnabledAdminExists() {
        AppUser first = admin(1L, true);
        AppUser second = admin(2L, true);
        when(userRepository.findEnabledByRoleForUpdate(Role.ADMIN))
                .thenReturn(List.of(first, second));
        when(userRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(first));
        when(userRepository.saveAndFlush(any(AppUser.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        UserResponse response = service.updateUser(
                1L,
                updateRequest(
                        first.getEmail(),
                        "Promoted Manager",
                        Role.MANAGER,
                        true
                )
        );

        assertThat(response.role()).isEqualTo(Role.MANAGER);
        assertThat(first.getRole()).isEqualTo(Role.MANAGER);

        InOrder order = inOrder(userRepository);
        order.verify(userRepository).findEnabledByRoleForUpdate(Role.ADMIN);
        order.verify(userRepository).findByIdForUpdate(1L);
        order.verify(userRepository).saveAndFlush(first);
        order.verifyNoMoreInteractions();
    }

    @Test
    void deletingOneOfMultipleEnabledAdminsSucceedsInLockFirstOrder() {
        AppUser first = admin(1L, true);
        AppUser second = admin(2L, true);
        when(userRepository.findEnabledByRoleForUpdate(Role.ADMIN))
                .thenReturn(List.of(first, second));
        when(userRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(first));

        service.deleteUser(1L);

        InOrder order = inOrder(userRepository);
        order.verify(userRepository).findEnabledByRoleForUpdate(Role.ADMIN);
        order.verify(userRepository).findByIdForUpdate(1L);
        order.verify(userRepository).delete(first);
        order.verify(userRepository).flush();
    }

    @Test
    void disabledAdminCanBeDeletedOrDemotedWithOnlyOneEnabledAdmin() {
        AppUser enabledAdmin = admin(1L, true);
        AppUser disabledAdmin = admin(2L, false);

        when(userRepository.findEnabledByRoleForUpdate(Role.ADMIN))
                .thenReturn(List.of(enabledAdmin));
        when(userRepository.findByIdForUpdate(2L))
                .thenReturn(Optional.of(disabledAdmin));

        service.deleteUser(2L);
        verify(userRepository).delete(disabledAdmin);

        clearInvocations(userRepository);
        when(userRepository.findEnabledByRoleForUpdate(Role.ADMIN))
                .thenReturn(List.of(enabledAdmin));
        when(userRepository.findByIdForUpdate(2L))
                .thenReturn(Optional.of(disabledAdmin));
        when(userRepository.saveAndFlush(any(AppUser.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        UserResponse response = service.updateUser(
                2L,
                updateRequest(
                        disabledAdmin.getEmail(),
                        "Demoted Disabled Admin",
                        Role.VIEWER,
                        false
                )
        );

        assertThat(response.role()).isEqualTo(Role.VIEWER);
    }

    @Test
    void nonAdminCanBeUpdatedWhenOnlyOneEnabledAdminExists() {
        AppUser enabledAdmin = admin(1L, true);
        AppUser viewer = user(5L, Role.VIEWER, true);
        when(userRepository.findEnabledByRoleForUpdate(Role.ADMIN))
                .thenReturn(List.of(enabledAdmin));
        when(userRepository.findByIdForUpdate(5L))
                .thenReturn(Optional.of(viewer));
        when(userRepository.saveAndFlush(any(AppUser.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        UserResponse response = service.updateUser(
                5L,
                updateRequest(
                        viewer.getEmail(),
                        "Updated Viewer",
                        Role.STOCK_KEEPER,
                        true
                )
        );

        assertThat(response.role()).isEqualTo(Role.STOCK_KEEPER);
        assertThat(response.fullName()).isEqualTo("Updated Viewer");
    }

    @Test
    void updateUserNormalizesEmailAndRejectsDuplicateEmail() {
        AppUser enabledAdmin = admin(1L, true);
        AppUser viewer = user(5L, Role.VIEWER, true);
        when(userRepository.findEnabledByRoleForUpdate(Role.ADMIN))
                .thenReturn(List.of(enabledAdmin));
        when(userRepository.findByIdForUpdate(5L))
                .thenReturn(Optional.of(viewer));
        when(userRepository.existsByEmail("taken@example.com")).thenReturn(true);

        UpdateUserRequest request = updateRequest(
                " Taken@Example.com ",
                "Updated Viewer",
                Role.VIEWER,
                true
        );

        assertThatThrownBy(() -> service.updateUser(5L, request))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(exception -> assertThat(
                        ((ResponseStatusException) exception).getStatusCode().value()
                ).isEqualTo(409));
        verify(userRepository, never()).saveAndFlush(any());
        assertThat(viewer.getEmail()).isEqualTo("admin5@example.com");
    }

    @Test
    void updateAndDeleteMissingUserReturnNotFoundAfterLocking() {
        when(userRepository.findEnabledByRoleForUpdate(Role.ADMIN))
                .thenReturn(List.of());
        when(userRepository.findByIdForUpdate(anyLong()))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.updateUser(
                99L,
                updateRequest("x@example.com", "X", Role.VIEWER, true)
        ))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("User not found");

        assertThatThrownBy(() -> service.deleteUser(99L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("User not found");

        verify(userRepository, never()).saveAndFlush(any());
        verify(userRepository, never()).delete(any());
        verify(userRepository, never()).flush();
    }

    @Test
    void readsReturnSafeResponsesAndMissingUserReturnsNotFound() {
        AppUser admin = admin(1L, true);
        when(userRepository.findAll()).thenReturn(List.of(admin));
        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));
        when(userRepository.findById(2L)).thenReturn(Optional.empty());

        List<UserResponse> users = service.getAllUsers();
        assertThat(users).hasSize(1);
        assertThat(users.get(0).username()).isEqualTo("admin1");
        assertThat(users.get(0).toString()).doesNotContain(
                "passwordHash",
                "bootstrapKey"
        );

        assertThat(service.getUserById(1L).id()).isEqualTo(1L);
        assertThatThrownBy(() -> service.getUserById(2L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("User not found");
        assertThatThrownBy(() -> service.getUserById(0L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("User not found");
    }

    @Test
    void writeMethodsAreTransactionalAndReadMethodsReadOnly() throws Exception {
        Transactional create = UserManagementService.class
                .getMethod("createUser", CreateUserRequest.class)
                .getAnnotation(Transactional.class);
        Transactional update = UserManagementService.class
                .getMethod("updateUser", Long.class, UpdateUserRequest.class)
                .getAnnotation(Transactional.class);
        Transactional delete = UserManagementService.class
                .getMethod("deleteUser", Long.class)
                .getAnnotation(Transactional.class);
        Transactional getAll = UserManagementService.class
                .getMethod("getAllUsers")
                .getAnnotation(Transactional.class);
        Transactional getById = UserManagementService.class
                .getMethod("getUserById", Long.class)
                .getAnnotation(Transactional.class);

        assertThat(create).isNotNull();
        assertThat(create.readOnly()).isFalse();
        assertThat(update).isNotNull();
        assertThat(update.readOnly()).isFalse();
        assertThat(delete).isNotNull();
        assertThat(delete.readOnly()).isFalse();
        assertThat(getAll).isNotNull();
        assertThat(getAll.readOnly()).isTrue();
        assertThat(getById).isNotNull();
        assertThat(getById.readOnly()).isTrue();
    }

    @Test
    void concurrentAdminRemovalsLeaveOneEnabledAdminWhenRepositoryLocksSerialize()
            throws Exception {

        AppUser first = admin(1L, true);
        AppUser second = admin(2L, true);
        Map<Long, AppUser> store = new ConcurrentHashMap<>();
        store.put(first.getId(), first);
        store.put(second.getId(), second);

        ReentrantLock databaseLock = new ReentrantLock();
        when(userRepository.findEnabledByRoleForUpdate(Role.ADMIN))
                .thenAnswer(invocation -> {
                    databaseLock.lock();
                    return store.values().stream()
                            .filter(user -> user.getRole() == Role.ADMIN
                                    && Boolean.TRUE.equals(user.getEnabled()))
                            .sorted(Comparator.comparing(AppUser::getId))
                            .toList();
                });
        when(userRepository.findByIdForUpdate(anyLong()))
                .thenAnswer(invocation -> Optional.ofNullable(
                        store.get(invocation.getArgument(0))
                ));
        when(userRepository.saveAndFlush(any(AppUser.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> firstResult = executor.submit(updateTask(
                    1L,
                    updateRequest(first.getEmail(), "First", Role.MANAGER, true),
                    start,
                    databaseLock
            ));
            Future<Integer> secondResult = executor.submit(updateTask(
                    2L,
                    updateRequest(second.getEmail(), "Second", Role.MANAGER, true),
                    start,
                    databaseLock
            ));

            start.countDown();
            List<Integer> statuses = List.of(
                    firstResult.get(5, TimeUnit.SECONDS),
                    secondResult.get(5, TimeUnit.SECONDS)
            );

            assertThat(statuses).containsExactlyInAnyOrder(200, 409);
            long enabledAdmins = store.values().stream()
                    .filter(user -> user.getRole() == Role.ADMIN
                            && Boolean.TRUE.equals(user.getEnabled()))
                    .count();
            assertThat(enabledAdmins).isEqualTo(1);
        } finally {
            executor.shutdownNow();
        }
    }

    private Callable<Integer> updateTask(
            Long id,
            UpdateUserRequest request,
            CountDownLatch start,
            ReentrantLock databaseLock) {

        return () -> {
            start.await();
            try {
                service.updateUser(id, request);
                return HttpStatus.OK.value();
            } catch (ResponseStatusException ex) {
                return ex.getStatusCode().value();
            } finally {
                if (databaseLock.isHeldByCurrentThread()) {
                    databaseLock.unlock();
                }
            }
        };
    }

    private static void assertLastAdminConflict(Runnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(exception -> {
                    ResponseStatusException statusException =
                            (ResponseStatusException) exception;
                    assertThat(statusException.getStatusCode().value())
                            .isEqualTo(409);
                    assertThat(statusException.getReason())
                            .isEqualTo("At least one enabled ADMIN must remain");
                });
    }

    private static AppUser admin(Long id, boolean enabled) {
        return user(id, Role.ADMIN, enabled);
    }

    private static AppUser user(Long id, Role role, boolean enabled) {
        AppUser user = new AppUser();
        user.setId(id);
        user.setUsername("admin" + id);
        user.setEmail("admin" + id + "@example.com");
        user.setPasswordHash("$2a$10$testhashvalue");
        user.setFullName("Admin " + id);
        user.setRole(role);
        user.setEnabled(enabled);
        user.setCreatedAt(CREATED_AT);
        user.setBootstrapKey(null);
        return user;
    }

    private static CreateUserRequest createRequest(
            String username,
            String email,
            String password,
            String fullName,
            Role role,
            Boolean enabled) {

        CreateUserRequest request = new CreateUserRequest();
        request.setUsername(username);
        request.setEmail(email);
        request.setPassword(password);
        request.setFullName(fullName);
        request.setRole(role);
        request.setEnabled(enabled);
        return request;
    }

    private static UpdateUserRequest updateRequest(
            String email,
            String fullName,
            Role role,
            boolean enabled) {

        UpdateUserRequest request = new UpdateUserRequest();
        request.setEmail(email);
        request.setFullName(fullName);
        request.setRole(role);
        request.setEnabled(enabled);
        return request;
    }
}
