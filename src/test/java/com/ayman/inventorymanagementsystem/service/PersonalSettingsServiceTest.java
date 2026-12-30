package com.ayman.inventorymanagementsystem.service;

import com.ayman.inventorymanagementsystem.dto.ChangePasswordRequest;
import com.ayman.inventorymanagementsystem.dto.PersonalRegionalPreferencesRequest;
import com.ayman.inventorymanagementsystem.dto.PersonalRegionalPreferencesResponse;
import com.ayman.inventorymanagementsystem.dto.UpdateProfileRequest;
import com.ayman.inventorymanagementsystem.dto.UserResponse;
import com.ayman.inventorymanagementsystem.entity.AppUser;
import com.ayman.inventorymanagementsystem.entity.DateDisplayFormat;
import com.ayman.inventorymanagementsystem.entity.Language;
import com.ayman.inventorymanagementsystem.entity.NumberDisplayFormat;
import com.ayman.inventorymanagementsystem.entity.Role;
import com.ayman.inventorymanagementsystem.entity.UserPreference;
import com.ayman.inventorymanagementsystem.exception.InvalidPasswordException;
import com.ayman.inventorymanagementsystem.repository.UserPreferenceRepository;
import com.ayman.inventorymanagementsystem.repository.UserRepository;
import com.ayman.inventorymanagementsystem.security.AuthenticatedUser;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests with mocked repositories. Concurrency tests here run against
 * in-memory maps behind Mockito stubs and verify service-level principal
 * routing only; they do not prove PostgreSQL {@code ON CONFLICT} atomicity or
 * real transaction row locking. Database-backed concurrency coverage remains
 * deferred until a separately approved DBA/disposable-database phase.
 */
class PersonalSettingsServiceTest {

    private static final String RAW_PASSWORD = "StrongPass!123";
    private static final String NEW_PASSWORD = "NewStrongPass!456";
    private static final String BOOTSTRAP_KEY = "bootstrap-secret-value";
    private static final LocalDateTime CREATED_AT =
            LocalDateTime.parse("2026-12-20T10:00:00");

    private UserRepository userRepository;
    private UserPreferenceRepository preferenceRepository;
    private BCryptPasswordEncoder passwordEncoder;
    private PersonalSettingsService service;
    private String passwordHash;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        preferenceRepository = mock(UserPreferenceRepository.class);
        passwordEncoder = spy(new BCryptPasswordEncoder(4));
        passwordHash = passwordEncoder.encode(RAW_PASSWORD);
        clearInvocations(passwordEncoder);
        service = new PersonalSettingsService(
                userRepository,
                preferenceRepository,
                passwordEncoder
        );
    }

    @Test
    void getProfileUsesOnlyPrincipalIdAndReturnsSafeFields() {
        AppUser ownUser = user(7L, "alice.admin", Role.ADMIN, true);
        when(userRepository.findById(7L)).thenReturn(Optional.of(ownUser));

        AuthenticatedUser principal = principal(7L, "alice.admin", Role.ADMIN);
        UserResponse response = service.getProfile(principal);

        assertThat(response.id()).isEqualTo(7L);
        assertThat(response.username()).isEqualTo("alice.admin");
        assertThat(response.email()).isEqualTo("alice.admin@example.com");
        assertThat(response.fullName()).isEqualTo("User 7");
        assertThat(response.role()).isEqualTo(Role.ADMIN);
        assertThat(response.enabled()).isTrue();
        assertThat(response.toString()).doesNotContain(
                passwordHash,
                BOOTSTRAP_KEY,
                "passwordHash",
                "bootstrapKey"
        );
        verify(userRepository).findById(7L);
        verify(userRepository, never()).findByIdForUpdate(anyLong());
        verifyNoInteractions(preferenceRepository);
    }

    @Test
    void getProfileRejectsMissingDisabledOrMissingPrincipal() {
        assertResponseStatus(() -> service.getProfile(null), 401);

        when(userRepository.findById(7L)).thenReturn(Optional.empty());
        assertResponseStatus(
                () -> service.getProfile(principal(7L, "alice", Role.VIEWER)),
                401
        );

        AppUser disabled = user(8L, "disabled", Role.MANAGER, false);
        when(userRepository.findById(8L)).thenReturn(Optional.of(disabled));
        assertResponseStatus(
                () -> service.getProfile(principal(8L, "disabled", Role.MANAGER)),
                401
        );
        verifyNoInteractions(preferenceRepository);
    }

    @Test
    void getRegionalPreferencesReturnsInheritedNullsWhenNoRowExists() {
        when(userRepository.findById(7L)).thenReturn(
                Optional.of(user(7L, "alice", Role.STOCK_KEEPER, true))
        );
        when(preferenceRepository.findForUser(7L)).thenReturn(Optional.empty());

        PersonalRegionalPreferencesResponse response =
                service.getRegionalPreferences(
                        principal(7L, "alice", Role.STOCK_KEEPER)
                );

        assertThat(response.language()).isNull();
        assertThat(response.timeZone()).isNull();
        assertThat(response.dateFormat()).isNull();
        assertThat(response.numberFormat()).isNull();
        assertThat(response.updatedAt()).isNull();
        verify(preferenceRepository).findForUser(7L);
        verify(userRepository, never()).findByIdForUpdate(anyLong());
    }

    @Test
    void getRegionalPreferencesMapsOnlyOwnRowAndRejectsDisabledAccount() {
        LocalDateTime updatedAt = LocalDateTime.parse("2026-12-22T12:00:00");
        when(userRepository.findById(7L)).thenReturn(
                Optional.of(user(7L, "alice", Role.VIEWER, true))
        );
        when(preferenceRepository.findForUser(7L)).thenReturn(
                Optional.of(new UserPreference(
                        7L,
                        Language.FR,
                        "Africa/Casablanca",
                        DateDisplayFormat.DMY_SLASH,
                        NumberDisplayFormat.SPACE_COMMA,
                        updatedAt
                ))
        );

        PersonalRegionalPreferencesResponse response =
                service.getRegionalPreferences(
                        principal(7L, "alice", Role.VIEWER)
                );

        assertThat(response.language()).isEqualTo(Language.FR);
        assertThat(response.timeZone()).isEqualTo("Africa/Casablanca");
        assertThat(response.dateFormat()).isEqualTo(DateDisplayFormat.DMY_SLASH);
        assertThat(response.numberFormat())
                .isEqualTo(NumberDisplayFormat.SPACE_COMMA);
        assertThat(response.updatedAt()).isEqualTo(updatedAt);
        verify(preferenceRepository).findForUser(7L);

        clearInvocations(preferenceRepository);
        when(userRepository.findById(8L)).thenReturn(
                Optional.of(user(8L, "disabled", Role.VIEWER, false))
        );
        assertResponseStatus(
                () -> service.getRegionalPreferences(
                        principal(8L, "disabled", Role.VIEWER)
                ),
                401
        );
        verifyNoInteractions(preferenceRepository);
    }

    @Test
    void updateProfileLocksOwnRowAndUpdatesOnlyPermittedFields() {
        AppUser own = user(7L, "alice.admin", Role.MANAGER, true);
        String originalHash = own.getPasswordHash();
        when(userRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(own));
        when(userRepository.existsByEmail("new.email@example.com"))
                .thenReturn(false);
        when(userRepository.saveAndFlush(own)).thenAnswer(invocation -> own);

        UserResponse response = service.updateProfile(
                principal(7L, "alice.admin", Role.MANAGER),
                new UpdateProfileRequest(
                        "  New Name  ",
                        "  New.Email@Example.com "
                )
        );

        assertThat(response.fullName()).isEqualTo("New Name");
        assertThat(response.email()).isEqualTo("new.email@example.com");
        assertThat(own.getUsername()).isEqualTo("alice.admin");
        assertThat(own.getRole()).isEqualTo(Role.MANAGER);
        assertThat(own.getEnabled()).isTrue();
        assertThat(own.getPasswordHash()).isEqualTo(originalHash);
        assertThat(own.getBootstrapKey()).isEqualTo(BOOTSTRAP_KEY);
        assertThat(own.getFullName()).isEqualTo("New Name");
        assertThat(own.getEmail()).isEqualTo("new.email@example.com");
        assertThat(response.toString()).doesNotContain(
                originalHash,
                BOOTSTRAP_KEY
        );

        verify(userRepository).findByIdForUpdate(7L);
        verify(userRepository).existsByEmail("new.email@example.com");
        verify(userRepository).saveAndFlush(own);
        verify(userRepository, never()).findById(anyLong());
    }

    @Test
    void updateProfileAllowsUnchangedNormalizedEmailWithoutDuplicateQuery() {
        AppUser own = user(7L, "alice.admin", Role.MANAGER, true);
        when(userRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(own));
        when(userRepository.saveAndFlush(own)).thenAnswer(invocation -> own);

        UserResponse response = service.updateProfile(
                principal(7L, "alice.admin", Role.MANAGER),
                new UpdateProfileRequest("Updated Name", " ALICE.ADMIN@EXAMPLE.COM ")
        );

        assertThat(response.email()).isEqualTo("alice.admin@example.com");
        assertThat(response.fullName()).isEqualTo("Updated Name");
        verify(userRepository, never()).existsByEmail(anyString());
        verify(userRepository).saveAndFlush(own);
    }

    @Test
    void updateProfileRejectsDuplicateEmailWithoutSavingOrMutating() {
        AppUser own = user(7L, "alice.admin", Role.MANAGER, true);
        String originalEmail = own.getEmail();
        String originalName = own.getFullName();
        when(userRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(own));
        when(userRepository.existsByEmail("taken@example.com")).thenReturn(true);

        assertResponseStatus(
                () -> service.updateProfile(
                        principal(7L, "alice.admin", Role.MANAGER),
                        new UpdateProfileRequest(
                                "Changed Name",
                                "taken@example.com"
                        )
                ),
                409
        );

        assertThat(own.getEmail()).isEqualTo(originalEmail);
        assertThat(own.getFullName()).isEqualTo(originalName);
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void updateProfileTranslatesConstraintViolationToSafeConflict() {
        AppUser own = user(7L, "alice.admin", Role.MANAGER, true);
        when(userRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(own));
        when(userRepository.existsByEmail("new@example.com")).thenReturn(false);
        when(userRepository.saveAndFlush(any(AppUser.class)))
                .thenThrow(new DataIntegrityViolationException(
                        "sensitive database detail " + passwordHash
                ));

        assertThatThrownBy(() -> service.updateProfile(
                principal(7L, "alice.admin", Role.MANAGER),
                new UpdateProfileRequest("New Name", "new@example.com")
        ))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageNotContaining(passwordHash)
                .hasMessageNotContaining("sensitive database detail")
                .satisfies(exception -> assertThat(
                        ((ResponseStatusException) exception)
                                .getStatusCode()
                                .value()
                ).isEqualTo(409));
    }

    @Test
    void updateProfileRejectsInvalidInputAndDisabledOrMissingAccounts() {
        assertResponseStatus(
                () -> service.updateProfile(
                        principal(7L, "alice", Role.VIEWER),
                        null
                ),
                400
        );
        assertResponseStatus(
                () -> service.updateProfile(
                        principal(7L, "alice", Role.VIEWER),
                        new UpdateProfileRequest(" ", "alice@example.com")
                ),
                400
        );
        assertResponseStatus(
                () -> service.updateProfile(
                        principal(7L, "alice", Role.VIEWER),
                        new UpdateProfileRequest("Alice", "not-an-email")
                ),
                400
        );
        verifyNoInteractions(userRepository, preferenceRepository);

        AppUser disabled = user(8L, "disabled", Role.VIEWER, false);
        when(userRepository.findByIdForUpdate(8L))
                .thenReturn(Optional.of(disabled));
        assertResponseStatus(
                () -> service.updateProfile(
                        principal(8L, "disabled", Role.VIEWER),
                        new UpdateProfileRequest(
                                "Disabled",
                                "disabled@example.com"
                        )
                ),
                401
        );
        verify(userRepository, never()).saveAndFlush(any());

        when(userRepository.findByIdForUpdate(9L)).thenReturn(Optional.empty());
        assertResponseStatus(
                () -> service.updateProfile(
                        principal(9L, "missing", Role.VIEWER),
                        new UpdateProfileRequest(
                                "Missing",
                                "missing@example.com"
                        )
                ),
                401
        );
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void changePasswordUpdatesOnlyOwnHashAfterCurrentPasswordVerification() {
        AppUser own = user(7L, "alice.admin", Role.STOCK_KEEPER, true);
        String originalHash = own.getPasswordHash();
        String originalEmail = own.getEmail();
        String originalUsername = own.getUsername();
        when(userRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(own));

        ChangePasswordRequest request = new ChangePasswordRequest(
                RAW_PASSWORD,
                NEW_PASSWORD
        );
        service.changePassword(
                principal(7L, "alice.admin", Role.STOCK_KEEPER),
                request
        );

        assertThat(own.getPasswordHash()).isNotEqualTo(originalHash);
        assertThat(passwordEncoder.matches(NEW_PASSWORD, own.getPasswordHash()))
                .isTrue();
        assertThat(passwordEncoder.matches(RAW_PASSWORD, own.getPasswordHash()))
                .isFalse();
        assertThat(own.getUsername()).isEqualTo(originalUsername);
        assertThat(own.getEmail()).isEqualTo(originalEmail);
        assertThat(own.getRole()).isEqualTo(Role.STOCK_KEEPER);
        assertThat(own.getEnabled()).isTrue();
        assertThat(own.getBootstrapKey()).isEqualTo(BOOTSTRAP_KEY);

        assertThat(request.toString())
                .doesNotContain(RAW_PASSWORD, NEW_PASSWORD)
                .contains("REDACTED");
        verify(userRepository).findByIdForUpdate(7L);
        verify(userRepository).saveAndFlush(own);
        verify(userRepository, never()).findById(anyLong());
        verifyNoInteractions(preferenceRepository);
    }

    @Test
    void changePasswordRejectsWrongCurrentPasswordWithoutSaving() {
        AppUser own = user(7L, "alice.admin", Role.VIEWER, true);
        String originalHash = own.getPasswordHash();
        when(userRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(own));
        when(passwordEncoder.matches("WrongPass!123", originalHash))
                .thenReturn(false);

        assertResponseStatus(
                () -> service.changePassword(
                        principal(7L, "alice.admin", Role.VIEWER),
                        new ChangePasswordRequest("WrongPass!123", NEW_PASSWORD)
                ),
                400
        );

        assertThat(own.getPasswordHash()).isEqualTo(originalHash);
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void changePasswordRejectsWeakSameOrBlankPasswordsBeforeMutation() {
        assertThatThrownBy(() -> service.changePassword(
                principal(7L, "alice", Role.VIEWER),
                new ChangePasswordRequest(RAW_PASSWORD, "short")
        )).isInstanceOf(InvalidPasswordException.class);
        verifyNoInteractions(userRepository, preferenceRepository);

        assertResponseStatus(
                () -> service.changePassword(
                        principal(7L, "alice", Role.VIEWER),
                        new ChangePasswordRequest("", NEW_PASSWORD)
                ),
                400
        );
        verifyNoInteractions(userRepository, preferenceRepository);

        AppUser own = user(7L, "alice", Role.VIEWER, true);
        String originalHash = own.getPasswordHash();
        when(userRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(own));

        assertResponseStatus(
                () -> service.changePassword(
                        principal(7L, "alice", Role.VIEWER),
                        new ChangePasswordRequest(RAW_PASSWORD, RAW_PASSWORD)
                ),
                400
        );
        assertThat(own.getPasswordHash()).isEqualTo(originalHash);
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void changePasswordRejectsOutOfPolicyCurrentPasswordBeforeBcrypt() {
        assertResponseStatus(
                () -> service.changePassword(
                        principal(7L, "alice", Role.VIEWER),
                        new ChangePasswordRequest(
                                "X".repeat(73),
                                NEW_PASSWORD
                        )
                ),
                400
        );
        assertResponseStatus(
                () -> service.changePassword(
                        principal(7L, "alice", Role.VIEWER),
                        new ChangePasswordRequest("short", NEW_PASSWORD)
                ),
                400
        );

        verifyNoInteractions(
                userRepository,
                preferenceRepository,
                passwordEncoder
        );
    }

    @Test
    void changePasswordRejectsDisabledOrMissingAccountWithoutSaving() {
        AppUser disabled = user(8L, "disabled", Role.ADMIN, false);
        when(userRepository.findByIdForUpdate(8L))
                .thenReturn(Optional.of(disabled));

        assertResponseStatus(
                () -> service.changePassword(
                        principal(8L, "disabled", Role.ADMIN),
                        new ChangePasswordRequest(RAW_PASSWORD, NEW_PASSWORD)
                ),
                401
        );
        verify(userRepository, never()).saveAndFlush(any());

        when(userRepository.findByIdForUpdate(9L)).thenReturn(Optional.empty());
        assertResponseStatus(
                () -> service.changePassword(
                        principal(9L, "missing", Role.ADMIN),
                        new ChangePasswordRequest(RAW_PASSWORD, NEW_PASSWORD)
                ),
                401
        );
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void updateRegionalPreferencesLocksPrincipalAndUpsertsOwnValuesAtomically() {
        AppUser own = user(7L, "alice", Role.MANAGER, true);
        LocalDateTime persistedAt = LocalDateTime.parse("2026-12-22T15:00:00");
        when(userRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(own));
        when(preferenceRepository.upsertForUser(
                eq(7L),
                eq("FR"),
                eq("Africa/Casablanca"),
                eq("DMY_SLASH"),
                eq("SPACE_COMMA"),
                any(LocalDateTime.class)
        )).thenReturn(1);
        when(preferenceRepository.findForUser(7L)).thenReturn(
                Optional.of(new UserPreference(
                        7L,
                        Language.FR,
                        "Africa/Casablanca",
                        DateDisplayFormat.DMY_SLASH,
                        NumberDisplayFormat.SPACE_COMMA,
                        persistedAt
                ))
        );

        PersonalRegionalPreferencesResponse response =
                service.updateRegionalPreferences(
                        principal(7L, "alice", Role.MANAGER),
                        new PersonalRegionalPreferencesRequest(
                                Language.FR,
                                "  Africa/Casablanca  ",
                                DateDisplayFormat.DMY_SLASH,
                                NumberDisplayFormat.SPACE_COMMA
                        )
                );

        assertThat(response.language()).isEqualTo(Language.FR);
        assertThat(response.timeZone()).isEqualTo("Africa/Casablanca");
        assertThat(response.dateFormat())
                .isEqualTo(DateDisplayFormat.DMY_SLASH);
        assertThat(response.numberFormat())
                .isEqualTo(NumberDisplayFormat.SPACE_COMMA);
        assertThat(response.updatedAt()).isEqualTo(persistedAt);

        ArgumentCaptor<LocalDateTime> updatedAtCaptor =
                ArgumentCaptor.forClass(LocalDateTime.class);
        verify(preferenceRepository).upsertForUser(
                eq(7L),
                eq("FR"),
                eq("Africa/Casablanca"),
                eq("DMY_SLASH"),
                eq("SPACE_COMMA"),
                updatedAtCaptor.capture()
        );
        assertThat(updatedAtCaptor.getValue()).isNotNull();
        verify(userRepository).findByIdForUpdate(7L);
        verify(userRepository, never()).findById(anyLong());
    }

    @Test
    void updateRegionalPreferencesAcceptsSupportedAliasesAndOffsetIdentifiers() {
        List<String> accepted = List.of(
                "Africa/Casablanca",
                "Asia/Beirut",
                "UTC",
                "GMT",
                "Etc/GMT+3",
                "US/Eastern",
                "Asia/Calcutta",
                "SystemV/AST4",
                "CET",
                "EST5EDT",
                "+03:00",
                "-05:30",
                "+0300",
                "-0530",
                "+03",
                "-05",
                "+18:00",
                "-18:00",
                "-00:00"
        );

        for (String timeZone : accepted) {
            assertThat(TimeZoneValidator.isValid(timeZone))
                    .as("accepted time zone %s", timeZone)
                    .isTrue();
        }

        for (String rejected : List.of(
                "",
                "   ",
                "Z",
                "GMT+3",
                "UTC+03:00",
                "GMT+03:00",
                "+3",
                "+0:00",
                "+18:30",
                "+19:00",
                "+23:59",
                "EST",
                "Mars/Olympus",
                "etc/utc",
                "A".repeat(65)
        )) {
            assertThat(TimeZoneValidator.isValid(rejected))
                    .as("rejected time zone %s", rejected)
                    .isFalse();
        }
    }

    @Test
    void updateRegionalPreferencesAllowsExplicitNullsToInheritDefaults() {
        AppUser own = user(7L, "alice", Role.VIEWER, true);
        LocalDateTime persistedAt = LocalDateTime.parse("2026-12-22T15:00:00");
        when(userRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(own));
        when(preferenceRepository.upsertForUser(
                eq(7L),
                nullable(String.class),
                nullable(String.class),
                nullable(String.class),
                nullable(String.class),
                any(LocalDateTime.class)
        )).thenReturn(1);
        when(preferenceRepository.findForUser(7L)).thenReturn(
                Optional.of(new UserPreference(
                        7L,
                        null,
                        null,
                        null,
                        null,
                        persistedAt
                ))
        );

        PersonalRegionalPreferencesResponse response =
                service.updateRegionalPreferences(
                        principal(7L, "alice", Role.VIEWER),
                        new PersonalRegionalPreferencesRequest(
                                null,
                                null,
                                null,
                                null
                        )
                );

        assertThat(response.language()).isNull();
        assertThat(response.timeZone()).isNull();
        assertThat(response.dateFormat()).isNull();
        assertThat(response.numberFormat()).isNull();
        assertThat(response.updatedAt()).isEqualTo(persistedAt);
        verify(preferenceRepository).upsertForUser(
                eq(7L),
                isNull(),
                isNull(),
                isNull(),
                isNull(),
                any(LocalDateTime.class)
        );
    }

    @Test
    void updateRegionalPreferencesRejectsInvalidTimeZoneAndInactiveAccount() {
        assertResponseStatus(
                () -> service.updateRegionalPreferences(
                        principal(7L, "alice", Role.VIEWER),
                        new PersonalRegionalPreferencesRequest(
                                Language.EN,
                                "  ",
                                null,
                                null
                        )
                ),
                400
        );
        assertResponseStatus(
                () -> service.updateRegionalPreferences(
                        principal(7L, "alice", Role.VIEWER),
                        new PersonalRegionalPreferencesRequest(
                                Language.EN,
                                "Mars/Olympus",
                                null,
                                null
                        )
                ),
                400
        );
        assertResponseStatus(
                () -> service.updateRegionalPreferences(
                        principal(7L, "alice", Role.VIEWER),
                        new PersonalRegionalPreferencesRequest(
                                Language.EN,
                                "A".repeat(65),
                                null,
                                null
                        )
                ),
                400
        );
        // Java accepts some identifiers that browsers reject or normalize
        // differently (Z, GMT+3, UTC+03:00, lowercase aliases). They must be
        // rejected here so a saved value always works in the frontend.
        for (String rejected : List.of(
                "Z",
                "GMT+3",
                "UTC+03:00",
                "GMT+03:00",
                "etc/utc",
                "utc",
                "EST",
                "+3",
                "+0:00",
                "+18:30",
                "+19:00",
                "+23:59"
        )) {
            assertResponseStatus(
                    () -> service.updateRegionalPreferences(
                            principal(7L, "alice", Role.VIEWER),
                            new PersonalRegionalPreferencesRequest(
                                    Language.EN,
                                    rejected,
                                    null,
                                    null
                            )
                    ),
                    400
            );
        }
        verifyNoInteractions(userRepository, preferenceRepository);

        AppUser disabled = user(8L, "disabled", Role.VIEWER, false);
        when(userRepository.findByIdForUpdate(8L))
                .thenReturn(Optional.of(disabled));
        assertResponseStatus(
                () -> service.updateRegionalPreferences(
                        principal(8L, "disabled", Role.VIEWER),
                        new PersonalRegionalPreferencesRequest(
                                Language.EN,
                                "UTC",
                                DateDisplayFormat.ISO,
                                NumberDisplayFormat.COMMA_DOT
                        )
                ),
                401
        );
        verify(preferenceRepository, never()).upsertForUser(
                anyLong(),
                anyString(),
                anyString(),
                anyString(),
                anyString(),
                any(LocalDateTime.class)
        );

        when(userRepository.findByIdForUpdate(9L)).thenReturn(Optional.empty());
        assertResponseStatus(
                () -> service.updateRegionalPreferences(
                        principal(9L, "missing", Role.VIEWER),
                        new PersonalRegionalPreferencesRequest(
                                Language.EN,
                                "UTC",
                                DateDisplayFormat.ISO,
                                NumberDisplayFormat.COMMA_DOT
                        )
                ),
                401
        );
    }

    @Test
    void updateRegionalPreferencesRejectsNullRequest() {
        assertResponseStatus(
                () -> service.updateRegionalPreferences(
                        principal(7L, "alice", Role.VIEWER),
                        null
                ),
                400
        );
        verifyNoInteractions(userRepository, preferenceRepository);
    }

    /**
     * In-memory stub test of principal-to-user routing; not a PostgreSQL
     * transaction-isolation test.
     */
    @Test
    void concurrentRegionalUpdatesForDifferentUsersRemainIsolated()
            throws Exception {

        Map<Long, AppUser> users = new ConcurrentHashMap<>();
        Map<Long, PersonalRegionalPreferencesRequest> requests =
                new ConcurrentHashMap<>();
        Set<Role> roles = EnumSet.allOf(Role.class);
        long id = 100L;
        for (Role role : roles) {
            users.put(id, user(id, "user" + id, role, true));
            requests.put(id, new PersonalRegionalPreferencesRequest(
                    id % 2 == 0 ? Language.FR : Language.EN,
                    id % 2 == 0 ? "Africa/Casablanca" : "Europe/Paris",
                    id % 2 == 0
                            ? DateDisplayFormat.DMY_SLASH
                            : DateDisplayFormat.ISO,
                    id % 2 == 0
                            ? NumberDisplayFormat.SPACE_COMMA
                            : NumberDisplayFormat.COMMA_DOT
            ));
            id++;
        }

        Map<Long, UserPreference> preferences = new ConcurrentHashMap<>();
        stubThreadSafePreferenceRepository(users, preferences);

        ExecutorService executor = Executors.newFixedThreadPool(users.size());
        CountDownLatch start = new CountDownLatch(1);
        List<Future<PersonalRegionalPreferencesResponse>> futures =
                new ArrayList<>();
        try {
            for (Map.Entry<Long, AppUser> entry : users.entrySet()) {
                Long userId = entry.getKey();
                AppUser appUser = entry.getValue();
                PersonalRegionalPreferencesRequest request =
                        requests.get(userId);

                futures.add(executor.submit(() -> {
                    start.await();
                    return service.updateRegionalPreferences(
                            new AuthenticatedUser(
                                    appUser.getId(),
                                    appUser.getUsername(),
                                    appUser.getRole()
                            ),
                            request
                    );
                }));
            }

            start.countDown();
            for (Future<PersonalRegionalPreferencesResponse> future : futures) {
                assertThat(future.get(10, TimeUnit.SECONDS)).isNotNull();
            }
        } finally {
            executor.shutdownNow();
        }

        assertThat(preferences).hasSize(users.size());
        for (Map.Entry<Long, PersonalRegionalPreferencesRequest> entry
                : requests.entrySet()) {

            UserPreference stored = preferences.get(entry.getKey());
            assertThat(stored).isNotNull();
            assertThat(stored.getUserId()).isEqualTo(entry.getKey());
            assertThat(stored.getLanguage().name())
                    .isEqualTo(entry.getValue().language().name());
            assertThat(stored.getTimeZone())
                    .isEqualTo(entry.getValue().timeZone());
            assertThat(stored.getDateFormat().name())
                    .isEqualTo(entry.getValue().dateFormat().name());
            assertThat(stored.getNumberFormat().name())
                    .isEqualTo(entry.getValue().numberFormat().name());
        }
    }

    /**
     * Verifies only that the mocked upsert stub computes one in-memory entry
     * for two concurrent calls. It does not exercise SQL execution, unique-key
     * conflict handling, row locking, or PostgreSQL atomicity.
     */
    @Test
    void concurrentFirstRegionalSaveForSameUserOnlyVerifiesStubbedSingleEntry()
            throws Exception {

        Map<Long, AppUser> users = new ConcurrentHashMap<>();
        AppUser own = user(7L, "alice", Role.ADMIN, true);
        users.put(7L, own);
        Map<Long, UserPreference> preferences = new ConcurrentHashMap<>();
        stubThreadSafePreferenceRepository(users, preferences);

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<PersonalRegionalPreferencesResponse> first =
                    executor.submit(() -> {
                        start.await();
                        return service.updateRegionalPreferences(
                                principal(7L, "alice", Role.ADMIN),
                                new PersonalRegionalPreferencesRequest(
                                        Language.EN,
                                        "UTC",
                                        DateDisplayFormat.ISO,
                                        NumberDisplayFormat.COMMA_DOT
                                )
                        );
                    });
            Future<PersonalRegionalPreferencesResponse> second =
                    executor.submit(() -> {
                        start.await();
                        return service.updateRegionalPreferences(
                                principal(7L, "alice", Role.ADMIN),
                                new PersonalRegionalPreferencesRequest(
                                        Language.FR,
                                        "Europe/Paris",
                                        DateDisplayFormat.DMY_SLASH,
                                        NumberDisplayFormat.SPACE_COMMA
                                )
                        );
                    });

            start.countDown();
            assertThat(first.get(10, TimeUnit.SECONDS)).isNotNull();
            assertThat(second.get(10, TimeUnit.SECONDS)).isNotNull();
        } finally {
            executor.shutdownNow();
        }

        assertThat(preferences).hasSize(1);
        UserPreference stored = preferences.get(7L);
        assertThat(stored).isNotNull();
        assertThat(stored.getUserId()).isEqualTo(7L);
        assertThat(stored.getLanguage()).isIn(Language.EN, Language.FR);
    }

    /**
     * Mimics an atomic upsert with an in-memory map for principal-routing
     * tests. This is not a substitute for executing the native SQL against
     * PostgreSQL with the runtime privilege set.
     */
    private void stubThreadSafePreferenceRepository(
            Map<Long, AppUser> users,
            Map<Long, UserPreference> preferences) {

        when(userRepository.findByIdForUpdate(anyLong()))
                .thenAnswer(invocation -> Optional.ofNullable(
                        users.get(invocation.getArgument(0, Long.class))
                ));

        when(preferenceRepository.upsertForUser(
                anyLong(),
                nullable(String.class),
                nullable(String.class),
                nullable(String.class),
                nullable(String.class),
                any(LocalDateTime.class)
        )).thenAnswer(invocation -> {
            Long userId = invocation.getArgument(0, Long.class);
            String language = invocation.getArgument(1, String.class);
            String timeZone = invocation.getArgument(2, String.class);
            String dateFormat = invocation.getArgument(3, String.class);
            String numberFormat = invocation.getArgument(4, String.class);
            LocalDateTime updatedAt = invocation.getArgument(5);

            preferences.compute(userId, (key, ignored) -> new UserPreference(
                    key,
                    language == null ? null : Language.valueOf(language),
                    timeZone,
                    dateFormat == null
                            ? null
                            : DateDisplayFormat.valueOf(dateFormat),
                    numberFormat == null
                            ? null
                            : NumberDisplayFormat.valueOf(numberFormat),
                    updatedAt
            ));
            return 1;
        });

        when(preferenceRepository.findForUser(anyLong()))
                .thenAnswer(invocation -> Optional.ofNullable(
                        preferences.get(invocation.getArgument(0, Long.class))
                ));
    }

    private AppUser user(Long id, String username, Role role, boolean enabled) {
        AppUser user = new AppUser();
        user.setId(id);
        user.setUsername(username);
        user.setEmail(username + "@example.com");
        user.setPasswordHash(passwordHash);
        user.setFullName("User " + id);
        user.setRole(role);
        user.setEnabled(enabled);
        user.setCreatedAt(CREATED_AT);
        user.setBootstrapKey(BOOTSTRAP_KEY);
        return user;
    }

    private static AuthenticatedUser principal(
            Long id,
            String username,
            Role role) {

        return new AuthenticatedUser(id, username, role);
    }

    private static void assertResponseStatus(
            ThrowingCallable callable,
            int expectedStatus) {

        assertThatThrownBy(callable)
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(exception -> assertThat(
                        ((ResponseStatusException) exception)
                                .getStatusCode()
                                .value()
                ).isEqualTo(expectedStatus));
    }
}
