package com.ayman.inventorymanagementsystem.controller;

import com.ayman.inventorymanagementsystem.dto.CreateUserRequest;
import com.ayman.inventorymanagementsystem.dto.UpdateUserRequest;
import com.ayman.inventorymanagementsystem.dto.UserResponse;
import com.ayman.inventorymanagementsystem.entity.Role;
import com.ayman.inventorymanagementsystem.exception.ResourceNotFoundException;
import com.ayman.inventorymanagementsystem.service.UserManagementService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class UserControllerTest {

    private static final String RAW_PASSWORD = "StrongPass!123";
    private static final String PASSWORD_HASH = "$2a$12$testhashvalue";
    private static final String BOOTSTRAP_KEY = "bootstrap-admin";
    private static final LocalDateTime CREATED_AT =
            LocalDateTime.parse("2026-12-20T10:00:00");

    private UserManagementService userManagementService;
    private MockMvc mockMvc;
    private UserResponse viewer;

    @BeforeEach
    void setUp() {
        userManagementService = mock(UserManagementService.class);
        mockMvc = MockMvcBuilders
                .standaloneSetup(new UserController(userManagementService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        viewer = new UserResponse(
                5L,
                "viewer",
                "viewer@example.com",
                "View User",
                Role.VIEWER,
                true,
                CREATED_AT
        );
    }

    @Test
    void getAllUsersReturnsSafeSummariesOnly() throws Exception {
        when(userManagementService.getAllUsers()).thenReturn(List.of(viewer));

        MvcResult result = mockMvc.perform(get("/api/users"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(5))
                .andExpect(jsonPath("$[0].username").value("viewer"))
                .andExpect(jsonPath("$[0].email").value("viewer@example.com"))
                .andExpect(jsonPath("$[0].fullName").value("View User"))
                .andExpect(jsonPath("$[0].role").value("VIEWER"))
                .andExpect(jsonPath("$[0].enabled").value(true))
                .andReturn();

        String responseBody = result.getResponse().getContentAsString();
        assertThat(responseBody)
                .doesNotContain(
                        "passwordHash",
                        "password",
                        "bootstrapKey",
                        PASSWORD_HASH,
                        BOOTSTRAP_KEY
                );
        verify(userManagementService).getAllUsers();
    }

    @Test
    void getUserByIdReturnsSafeSummaryAndMissingUserReturnsExact404()
            throws Exception {

        when(userManagementService.getUserById(5L)).thenReturn(viewer);
        when(userManagementService.getUserById(99L))
                .thenThrow(new ResourceNotFoundException("User not found"));

        mockMvc.perform(get("/api/users/5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(5))
                .andExpect(jsonPath("$.username").value("viewer"))
                .andExpect(jsonPath("$.role").value("VIEWER"));

        mockMvc.perform(get("/api/users/99"))
                .andExpect(status().isNotFound())
                .andExpect(content().json(
                        "{\"status\":404,\"message\":\"User not found\"}",
                        JsonCompareMode.STRICT
                ));
    }

    @Test
    void createUserIgnoresUnknownSensitiveFieldsAndReturns201WithoutSecrets()
            throws Exception {

        when(userManagementService.createUser(any(CreateUserRequest.class)))
                .thenReturn(viewer);

        MvcResult result = mockMvc.perform(post("/api/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "viewer",
                                  "email": "viewer@example.com",
                                  "password": "StrongPass!123",
                                  "fullName": "View User",
                                  "role": "VIEWER",
                                  "enabled": true,
                                  "id": 999,
                                  "passwordHash": "$2a$12$testhashvalue",
                                  "bootstrapKey": "bootstrap-admin"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(5))
                .andExpect(jsonPath("$.username").value("viewer"))
                .andExpect(jsonPath("$.role").value("VIEWER"))
                .andReturn();

        ArgumentCaptor<CreateUserRequest> captor =
                ArgumentCaptor.forClass(CreateUserRequest.class);
        verify(userManagementService).createUser(captor.capture());
        CreateUserRequest captured = captor.getValue();

        assertThat(captured.getUsername()).isEqualTo("viewer");
        assertThat(captured.getEmail()).isEqualTo("viewer@example.com");
        assertThat(captured.getPassword()).isEqualTo(RAW_PASSWORD);
        assertThat(captured.getFullName()).isEqualTo("View User");
        assertThat(captured.getRole()).isEqualTo(Role.VIEWER);
        assertThat(captured.getEnabled()).isTrue();
        assertThat(captured.toString())
                .contains("password=REDACTED")
                .doesNotContain(RAW_PASSWORD, PASSWORD_HASH, BOOTSTRAP_KEY);

        String responseBody = result.getResponse().getContentAsString();
        assertThat(responseBody)
                .doesNotContain(
                        RAW_PASSWORD,
                        PASSWORD_HASH,
                        BOOTSTRAP_KEY,
                        "passwordHash",
                        "bootstrapKey"
                );
    }

    @Test
    void createUserValidationAndMalformedBodyReturnSafe400WithoutCallingService()
            throws Exception {

        MvcResult validationResult = mockMvc.perform(post("/api/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "viewer@example.com",
                                  "password": "StrongPass!123",
                                  "fullName": "View User",
                                  "role": "VIEWER"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andReturn();

        assertThat(validationResult.getResponse().getContentAsString())
                .doesNotContain(RAW_PASSWORD, PASSWORD_HASH, BOOTSTRAP_KEY);

        mockMvc.perform(post("/api/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "viewer",
                                  "email": "viewer@example.com",
                                  "password": "StrongPass!123",
                                  "fullName": "View User",
                                  "role": "SUPERUSER"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(content().json(
                        "{\"status\":400,\"message\":\"Invalid request\"}",
                        JsonCompareMode.STRICT
                ));

        verifyNoInteractions(userManagementService);
    }

    @Test
    void updateUserIgnoresImmutableAndSensitiveFieldsAndTranslatesLastAdminConflict()
            throws Exception {

        UserResponse updated = new UserResponse(
                5L,
                "viewer",
                "manager@example.com",
                "Promoted User",
                Role.MANAGER,
                true,
                CREATED_AT
        );
        when(userManagementService.updateUser(
                eq(5L),
                any(UpdateUserRequest.class)
        )).thenReturn(updated);

        MvcResult result = mockMvc.perform(put("/api/users/5")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "manager@example.com",
                                  "fullName": "Promoted User",
                                  "role": "MANAGER",
                                  "enabled": true,
                                  "username": "hacked",
                                  "password": "AnotherPass!123",
                                  "bootstrapKey": "bootstrap-admin"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("MANAGER"))
                .andExpect(jsonPath("$.email").value("manager@example.com"))
                .andReturn();

        ArgumentCaptor<UpdateUserRequest> captor =
                ArgumentCaptor.forClass(UpdateUserRequest.class);
        verify(userManagementService).updateUser(eq(5L), captor.capture());
        UpdateUserRequest captured = captor.getValue();

        assertThat(captured.getEmail()).isEqualTo("manager@example.com");
        assertThat(captured.getFullName()).isEqualTo("Promoted User");
        assertThat(captured.getRole()).isEqualTo(Role.MANAGER);
        assertThat(captured.getEnabled()).isTrue();
        assertThat(captured.toString())
                .doesNotContain("hacked", "AnotherPass!123", BOOTSTRAP_KEY);

        assertThat(result.getResponse().getContentAsString())
                .doesNotContain(
                        "AnotherPass!123",
                        "passwordHash",
                        "bootstrapKey"
                );

        when(userManagementService.updateUser(
                eq(1L),
                any(UpdateUserRequest.class)
        )).thenThrow(new ResponseStatusException(
                HttpStatus.CONFLICT,
                "At least one enabled ADMIN must remain"
        ));

        mockMvc.perform(put("/api/users/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "admin@example.com",
                                  "fullName": "Last Admin",
                                  "role": "MANAGER",
                                  "enabled": true
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(content().json(
                        "{\"status\":409,\"message\":\"At least one enabled ADMIN must remain\"}",
                        JsonCompareMode.STRICT
                ));
    }

    @Test
    void deleteUserReturns204AndMissingUserReturnsExact404() throws Exception {
        mockMvc.perform(delete("/api/users/5"))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
        verify(userManagementService).deleteUser(5L);

        doThrow(new ResourceNotFoundException("User not found"))
                .when(userManagementService)
                .deleteUser(99L);

        mockMvc.perform(delete("/api/users/99"))
                .andExpect(status().isNotFound())
                .andExpect(content().json(
                        "{\"status\":404,\"message\":\"User not found\"}",
                        JsonCompareMode.STRICT
                ));
    }
}
