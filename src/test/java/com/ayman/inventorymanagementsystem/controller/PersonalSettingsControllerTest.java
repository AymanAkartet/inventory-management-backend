package com.ayman.inventorymanagementsystem.controller;

import com.ayman.inventorymanagementsystem.dto.ChangePasswordRequest;
import com.ayman.inventorymanagementsystem.dto.PersonalRegionalPreferencesRequest;
import com.ayman.inventorymanagementsystem.dto.PersonalRegionalPreferencesResponse;
import com.ayman.inventorymanagementsystem.dto.UpdateProfileRequest;
import com.ayman.inventorymanagementsystem.dto.UserResponse;
import com.ayman.inventorymanagementsystem.entity.DateDisplayFormat;
import com.ayman.inventorymanagementsystem.entity.Language;
import com.ayman.inventorymanagementsystem.entity.NumberDisplayFormat;
import com.ayman.inventorymanagementsystem.entity.Role;
import com.ayman.inventorymanagementsystem.security.AuthenticatedUser;
import com.ayman.inventorymanagementsystem.service.PersonalSettingsService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PersonalSettingsControllerTest {

    private static final String PASSWORD_HASH = "$2a$12$testhashvalue";
    private static final String BOOTSTRAP_KEY = "bootstrap-marker-secret-value";
    private static final LocalDateTime CREATED_AT =
            LocalDateTime.parse("2026-12-20T10:00:00");

    private PersonalSettingsService service;
    private MockMvc mockMvc;
    private UserResponse managerProfile;

    @BeforeEach
    void setUp() {
        service = mock(PersonalSettingsService.class);
        mockMvc = MockMvcBuilders
                .standaloneSetup(new PersonalSettingsController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(
                        new AuthenticationPrincipalArgumentResolver()
                )
                .build();
        managerProfile = new UserResponse(
                7L,
                "alice.manager",
                "alice.manager@example.com",
                "Alice Manager",
                Role.MANAGER,
                true,
                CREATED_AT
        );
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void getProfileUsesAuthenticatedPrincipalAndIgnoresIdentityOverrides()
            throws Exception {

        AuthenticatedUser principal = authenticate(
                7L,
                "alice.manager",
                Role.MANAGER
        );
        when(service.getProfile(principal)).thenReturn(managerProfile);

        MvcResult result = mockMvc.perform(get("/api/settings/personal")
                        .header("X-User-Id", "999")
                        .header("X-Account-Id", "999")
                        .param("userId", "999")
                        .param("id", "999")
                        .param("username", "attacker")
                        .param("role", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.username").value("alice.manager"))
                .andExpect(jsonPath("$.email").value("alice.manager@example.com"))
                .andExpect(jsonPath("$.fullName").value("Alice Manager"))
                .andExpect(jsonPath("$.role").value("MANAGER"))
                .andExpect(jsonPath("$.enabled").value(true))
                .andReturn();

        String responseBody = result.getResponse().getContentAsString();
        assertThat(responseBody).doesNotContain(
                "passwordHash",
                "bootstrapKey",
                PASSWORD_HASH,
                BOOTSTRAP_KEY,
                "attacker",
                "\"id\":999"
        );
        ArgumentCaptor<AuthenticatedUser> principalCaptor =
                ArgumentCaptor.forClass(AuthenticatedUser.class);
        verify(service).getProfile(principalCaptor.capture());
        assertThat(principalCaptor.getValue()).isEqualTo(principal);
        verify(service, org.mockito.Mockito.never())
                .updateProfile(any(), any());
    }

    @Test
    void updateProfileForwardsOnlyAllowlistedFieldsAndReturnsSafeUser()
            throws Exception {

        AuthenticatedUser principal = authenticate(
                7L,
                "alice.manager",
                Role.MANAGER
        );
        UserResponse updated = new UserResponse(
                7L,
                "alice.manager",
                "new.email@example.com",
                "New Name",
                Role.MANAGER,
                true,
                CREATED_AT
        );
        when(service.updateProfile(eq(principal), any(UpdateProfileRequest.class)))
                .thenReturn(updated);

        MvcResult result = mockMvc.perform(put("/api/settings/personal/profile")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-User-Id", "999")
                        .content("""
                                {
                                  "fullName": "New Name",
                                  "email": "new.email@example.com",
                                  "userId": 999,
                                  "id": 999,
                                  "username": "attacker",
                                  "role": "ADMIN",
                                  "enabled": false,
                                  "passwordHash": "$2a$12$testhashvalue",
                                  "bootstrapKey": "bootstrap-marker-secret-value"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.username").value("alice.manager"))
                .andExpect(jsonPath("$.email").value("new.email@example.com"))
                .andExpect(jsonPath("$.fullName").value("New Name"))
                .andExpect(jsonPath("$.role").value("MANAGER"))
                .andExpect(jsonPath("$.enabled").value(true))
                .andReturn();

        ArgumentCaptor<UpdateProfileRequest> requestCaptor =
                ArgumentCaptor.forClass(UpdateProfileRequest.class);
        verify(service).updateProfile(eq(principal), requestCaptor.capture());
        UpdateProfileRequest captured = requestCaptor.getValue();
        assertThat(captured.fullName()).isEqualTo("New Name");
        assertThat(captured.email()).isEqualTo("new.email@example.com");

        String responseBody = result.getResponse().getContentAsString();
        assertThat(responseBody).doesNotContain(
                "passwordHash",
                "bootstrapKey",
                PASSWORD_HASH,
                BOOTSTRAP_KEY,
                "attacker",
                "\"id\":999",
                "\"role\":\"ADMIN\""
        );
    }

    @Test
    void updateProfileValidationAndMalformedJsonReturnSafe400WithoutService() {
        authenticate(7L, "alice.manager", Role.MANAGER);

        assertThat(Arrays.asList(
                """
                {"fullName": " ", "email": "alice@example.com"}
                """,
                """
                {"fullName": "Alice", "email": "not-an-email"}
                """,
                """
                {"fullName": "Alice"}
                """,
                "not-json"
        )).allSatisfy(body -> {
            try {
                mockMvc.perform(put("/api/settings/personal/profile")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                        .andExpect(status().isBadRequest());
            } catch (Exception ex) {
                throw new AssertionError(ex);
            }
        });

        verifyNoInteractions(service);
    }

    @Test
    void changePasswordIgnoresForgedFieldsReturns204AndRedactsInput()
            throws Exception {

        AuthenticatedUser principal = authenticate(7L, "alice.manager", Role.MANAGER);
        doNothing().when(service).changePassword(
                eq(principal),
                any(ChangePasswordRequest.class)
        );

        MvcResult result = mockMvc.perform(put("/api/settings/personal/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "currentPassword": "CurrentPass!123",
                                  "newPassword": "NewPass!456789",
                                  "userId": 999,
                                  "id": 999,
                                  "username": "attacker",
                                  "role": "ADMIN",
                                  "enabled": false,
                                  "passwordHash": "$2a$12$testhashvalue",
                                  "bootstrapKey": "bootstrap-marker-secret-value"
                                }
                                """))
                .andExpect(status().isNoContent())
                .andReturn();

        assertThat(result.getResponse().getContentAsString()).isEmpty();

        ArgumentCaptor<ChangePasswordRequest> requestCaptor =
                ArgumentCaptor.forClass(ChangePasswordRequest.class);
        verify(service).changePassword(eq(principal), requestCaptor.capture());
        ChangePasswordRequest captured = requestCaptor.getValue();
        assertThat(captured.currentPassword()).isEqualTo("CurrentPass!123");
        assertThat(captured.newPassword()).isEqualTo("NewPass!456789");
        assertThat(captured.toString())
                .doesNotContain("CurrentPass!123", "NewPass!456789")
                .contains("REDACTED");
    }

    @Test
    void changePasswordValidationFailureReturns400WithoutService() {
        authenticate(7L, "alice.manager", Role.MANAGER);

        try {
            mockMvc.perform(put("/api/settings/personal/password")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "currentPassword": "CurrentPass!123"
                                    }
                                    """))
                    .andExpect(status().isBadRequest());
        } catch (Exception ex) {
            throw new AssertionError(ex);
        }

        verifyNoInteractions(service);
    }

    @Test
    void getRegionalPreferencesUsesPrincipalAndReturnsOnlyPreferenceFields()
            throws Exception {

        AuthenticatedUser principal = authenticate(7L, "alice.manager", Role.VIEWER);
        when(service.getRegionalPreferences(principal)).thenReturn(
                new PersonalRegionalPreferencesResponse(
                        Language.FR,
                        "Africa/Casablanca",
                        DateDisplayFormat.DMY_SLASH,
                        NumberDisplayFormat.SPACE_COMMA,
                        LocalDateTime.parse("2026-12-22T12:00:00")
                )
        );

        MvcResult result = mockMvc.perform(
                        get("/api/settings/personal/regional")
                                .header("X-User-Id", "999")
                                .param("userId", "999"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.language").value("FR"))
                .andExpect(jsonPath("$.timeZone").value("Africa/Casablanca"))
                .andExpect(jsonPath("$.dateFormat").value("DMY_SLASH"))
                .andExpect(jsonPath("$.numberFormat").value("SPACE_COMMA"))
                .andReturn();

        assertThat(result.getResponse().getContentAsString())
                .doesNotContain("userId", "999", "passwordHash", "bootstrapKey");
        verify(service).getRegionalPreferences(principal);
    }

    @Test
    void updateRegionalPreferencesBindsOnlyAllowlistedFields()
            throws Exception {

        AuthenticatedUser principal = authenticate(7L, "alice.manager", Role.VIEWER);
        when(service.updateRegionalPreferences(
                eq(principal),
                any(PersonalRegionalPreferencesRequest.class)
        )).thenReturn(new PersonalRegionalPreferencesResponse(
                Language.FR,
                "Africa/Casablanca",
                DateDisplayFormat.DMY_SLASH,
                NumberDisplayFormat.SPACE_COMMA,
                LocalDateTime.parse("2026-12-22T12:00:00")
        ));

        MvcResult result = mockMvc.perform(
                        put("/api/settings/personal/regional")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {
                                          "language": "FR",
                                          "timeZone": "Africa/Casablanca",
                                          "dateFormat": "DMY_SLASH",
                                          "numberFormat": "SPACE_COMMA",
                                          "userId": 999,
                                          "id": 999,
                                          "username": "attacker",
                                          "role": "ADMIN",
                                          "enabled": false,
                                          "passwordHash": "$2a$12$testhashvalue",
                                          "bootstrapKey": "bootstrap-marker-secret-value"
                                        }
                                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.language").value("FR"))
                .andExpect(jsonPath("$.timeZone").value("Africa/Casablanca"))
                .andExpect(jsonPath("$.dateFormat").value("DMY_SLASH"))
                .andExpect(jsonPath("$.numberFormat").value("SPACE_COMMA"))
                .andReturn();

        ArgumentCaptor<PersonalRegionalPreferencesRequest> requestCaptor =
                ArgumentCaptor.forClass(PersonalRegionalPreferencesRequest.class);
        verify(service).updateRegionalPreferences(
                eq(principal),
                requestCaptor.capture()
        );
        PersonalRegionalPreferencesRequest captured =
                requestCaptor.getValue();
        assertThat(captured.language()).isEqualTo(Language.FR);
        assertThat(captured.timeZone()).isEqualTo("Africa/Casablanca");
        assertThat(captured.dateFormat())
                .isEqualTo(DateDisplayFormat.DMY_SLASH);
        assertThat(captured.numberFormat())
                .isEqualTo(NumberDisplayFormat.SPACE_COMMA);

        String responseBody = result.getResponse().getContentAsString();
        assertThat(responseBody).doesNotContain(
                "userId",
                "username",
                "role",
                "enabled",
                "passwordHash",
                "bootstrapKey",
                PASSWORD_HASH,
                BOOTSTRAP_KEY,
                "attacker"
        );
    }

    @Test
    void updateRegionalPreferencesRejectsInvalidValuesWithoutService() {
        authenticate(7L, "alice.manager", Role.VIEWER);

        List<String> invalidBodies = List.of(
                "{\"language\":\"DE\"}",
                "{\"dateFormat\":\"YMD\"}",
                "{\"numberFormat\":\"DOT_SPACE\"}",
                "{\"timeZone\":\""
                        + "A".repeat(65) + "\"}",
                "not-json"
        );

        for (String body : invalidBodies) {
            try {
                mockMvc.perform(put("/api/settings/personal/regional")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                        .andExpect(status().isBadRequest());
            } catch (Exception ex) {
                throw new AssertionError(ex);
            }
        }

        verifyNoInteractions(service);
    }

    @Test
    void controllerExposesExactlyFivePersonalMappingsWithoutTargetIdentityInput()
            throws Exception {

        List<Method> mappingMethods = Arrays.stream(
                        PersonalSettingsController.class.getDeclaredMethods()
                )
                .filter(method -> method.isAnnotationPresent(GetMapping.class)
                        || method.isAnnotationPresent(PutMapping.class))
                .toList();

        assertThat(mappingMethods).hasSize(5);

        Set<String> mappings = mappingMethods.stream()
                .map(method -> {
                    if (method.isAnnotationPresent(GetMapping.class)) {
                        String path = method.getAnnotation(GetMapping.class)
                                .value().length == 0
                                ? ""
                                : method.getAnnotation(GetMapping.class).value()[0];
                        return "GET " + path;
                    }
                    return "PUT " + method.getAnnotation(PutMapping.class)
                            .value()[0];
                })
                .collect(Collectors.toSet());

        assertThat(mappings).containsExactlyInAnyOrder(
                "GET ",
                "PUT /profile",
                "PUT /password",
                "GET /regional",
                "PUT /regional"
        );

        for (Method method : mappingMethods) {
            for (Parameter parameter : method.getParameters()) {
                assertThat(parameter.isAnnotationPresent(PathVariable.class))
                        .isFalse();
                assertThat(parameter.isAnnotationPresent(RequestParam.class))
                        .isFalse();
                assertThat(parameter.isAnnotationPresent(RequestHeader.class))
                        .isFalse();
                if (parameter.isAnnotationPresent(RequestBody.class)) {
                    assertThat(parameter.getType()).isIn(
                            UpdateProfileRequest.class,
                            ChangePasswordRequest.class,
                            PersonalRegionalPreferencesRequest.class
                    );
                }
            }
        }

        Set<String> forbiddenFields = Set.of(
                "userId",
                "id",
                "username",
                "role",
                "enabled",
                "passwordHash",
                "bootstrapKey"
        );

        for (Class<?> requestType : List.of(
                UpdateProfileRequest.class,
                ChangePasswordRequest.class,
                PersonalRegionalPreferencesRequest.class
        )) {
            Set<String> componentNames = Arrays.stream(
                            requestType.getRecordComponents()
                    )
                    .map(component -> component.getName())
                    .collect(Collectors.toSet());

            assertThat(componentNames).doesNotContainAnyElementsOf(
                    forbiddenFields
            );
        }
    }

    private static AuthenticatedUser authenticate(
            Long id,
            String username,
            Role role) {

        AuthenticatedUser principal = new AuthenticatedUser(
                id,
                username,
                role
        );
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        principal,
                        null,
                        List.of(new SimpleGrantedAuthority(
                                "ROLE_" + role.name()
                        ))
                )
        );
        return principal;
    }
}
