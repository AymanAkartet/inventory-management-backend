package com.ayman.inventorymanagementsystem.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AppUserTest {

    private static final String PASSWORD_HASH = "bcrypt-hash-secret-value";
    private static final String BOOTSTRAP_KEY = "bootstrap-marker-secret-value";

    @Test
    void roleEnumContainsExactlyTheApprovedRoles() {
        assertArrayEquals(
                new Role[]{Role.ADMIN, Role.MANAGER, Role.STOCK_KEEPER, Role.VIEWER},
                Role.values()
        );
    }

    @Test
    void newAccountHasNoImplicitPasswordRoleEnabledOrBootstrapDefaults() {
        AppUser user = new AppUser();

        assertNull(user.getId());
        assertNull(user.getUsername());
        assertNull(user.getEmail());
        assertNull(user.getPasswordHash());
        assertNull(user.getFullName());
        assertNull(user.getRole());
        assertNull(user.getEnabled());
        assertNull(user.getCreatedAt());
        assertNull(user.getBootstrapKey());
    }

    @Test
    void entityMapsToAppUsersWithIndependentUniqueConstraints() {
        Table table = AppUser.class.getAnnotation(Table.class);

        assertNotNull(table);
        assertEquals("app_users", table.name());
        assertEquals(3, table.uniqueConstraints().length);

        Map<String, String> constraintNamesByColumn = new HashMap<>();
        for (UniqueConstraint constraint : table.uniqueConstraints()) {
            assertEquals(1, constraint.columnNames().length);
            constraintNamesByColumn.put(constraint.columnNames()[0], constraint.name());
        }

        assertEquals(
                Set.of("username", "email", "bootstrap_key"),
                constraintNamesByColumn.keySet()
        );
        assertEquals("uk_app_users_username", constraintNamesByColumn.get("username"));
        assertEquals("uk_app_users_email", constraintNamesByColumn.get("email"));
        assertEquals("uk_app_users_bootstrap_key", constraintNamesByColumn.get("bootstrap_key"));
    }

    @Test
    void usernameEmailAndSensitiveColumnMetadataMatchPersistenceRules() throws Exception {
        Column username = column("username");
        Column email = column("email");
        Column passwordHash = column("passwordHash");
        Column bootstrapKey = column("bootstrapKey");

        assertFalse(username.nullable());
        assertFalse(email.nullable());
        assertFalse(passwordHash.nullable());
        assertEquals("password_hash", passwordHash.name());
        assertTrue(bootstrapKey.nullable());
        assertEquals("bootstrap_key", bootstrapKey.name());
    }

    @Test
    void jsonSerializationExcludesPasswordHashAndBootstrapKey() throws Exception {
        AppUser user = populatedUser();

        String json = new ObjectMapper().writeValueAsString(user);

        assertTrue(json.contains("\"username\":\"admin\""));
        assertTrue(json.contains("\"role\":\"ADMIN\""));
        assertFalse(json.contains("passwordHash"));
        assertFalse(json.contains(PASSWORD_HASH));
        assertFalse(json.contains("bootstrapKey"));
        assertFalse(json.contains(BOOTSTRAP_KEY));
    }

    @Test
    void toStringExcludesPasswordHashAndBootstrapKey() {
        String text = populatedUser().toString();

        assertTrue(text.contains("username='admin'"));
        assertFalse(text.contains("passwordHash"));
        assertFalse(text.contains(PASSWORD_HASH));
        assertFalse(text.contains("bootstrapKey"));
        assertFalse(text.contains(BOOTSTRAP_KEY));
    }

    private static AppUser populatedUser() {
        AppUser user = new AppUser();
        user.setId(7L);
        user.setUsername("admin");
        user.setEmail("admin@example.com");
        user.setPasswordHash(PASSWORD_HASH);
        user.setFullName("Inventory Admin");
        user.setRole(Role.ADMIN);
        user.setEnabled(true);
        user.setBootstrapKey(BOOTSTRAP_KEY);
        return user;
    }

    private static Column column(String fieldName) throws NoSuchFieldException {
        return AppUser.class.getDeclaredField(fieldName).getAnnotation(Column.class);
    }
}
