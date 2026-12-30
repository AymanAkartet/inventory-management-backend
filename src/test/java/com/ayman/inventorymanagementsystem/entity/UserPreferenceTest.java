package com.ayman.inventorymanagementsystem.entity;

import jakarta.persistence.Column;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UserPreferenceTest {

    @Test
    void approvedEnumValuesMatchDatabaseCheckConstraints() {
        assertArrayEquals(
                new Language[]{
                        Language.EN,
                        Language.TR,
                        Language.FR,
                        Language.AR
                },
                Language.values()
        );
        assertArrayEquals(
                new DateDisplayFormat[]{
                        DateDisplayFormat.ISO,
                        DateDisplayFormat.DMY_SLASH,
                        DateDisplayFormat.MDY_SLASH
                },
                DateDisplayFormat.values()
        );
        assertArrayEquals(
                new NumberDisplayFormat[]{
                        NumberDisplayFormat.COMMA_DOT,
                        NumberDisplayFormat.DOT_COMMA,
                        NumberDisplayFormat.SPACE_COMMA
                },
                NumberDisplayFormat.values()
        );
    }

    @Test
    void entityMapsToPublicUserPreferencesTable() {
        Table table = UserPreference.class.getAnnotation(Table.class);

        assertNotNull(table);
        assertEquals("user_preferences", table.name());
        assertEquals("public", table.schema());
    }

    @Test
    void userIdIsTheImmutablePrimaryKeyWithNoPublicSetter() throws Exception {
        Column userId = column("userId");
        Id id = UserPreference.class.getDeclaredField("userId")
                .getAnnotation(Id.class);

        assertNotNull(id);
        assertEquals("user_id", userId.name());
        assertFalse(userId.nullable());
        assertFalse(userId.updatable());
        assertThrows(
                NoSuchMethodException.class,
                () -> UserPreference.class.getDeclaredMethod(
                        "setUserId",
                        Long.class
                )
        );
    }

    @Test
    void preferenceColumnsAndEnumMappingsMatchMigration() throws Exception {
        Column language = column("language");
        Column timeZone = column("timeZone");
        Column dateFormat = column("dateFormat");
        Column numberFormat = column("numberFormat");
        Column updatedAt = column("updatedAt");

        assertTrue(language.nullable());
        assertEquals(8, language.length());
        assertEquals(
                EnumType.STRING,
                field("language").getAnnotation(Enumerated.class).value()
        );

        assertTrue(timeZone.nullable());
        assertEquals("time_zone", timeZone.name());
        assertEquals(64, timeZone.length());

        assertTrue(dateFormat.nullable());
        assertEquals("date_format", dateFormat.name());
        assertEquals(16, dateFormat.length());
        assertEquals(
                EnumType.STRING,
                field("dateFormat").getAnnotation(Enumerated.class).value()
        );

        assertTrue(numberFormat.nullable());
        assertEquals("number_format", numberFormat.name());
        assertEquals(16, numberFormat.length());
        assertEquals(
                EnumType.STRING,
                field("numberFormat").getAnnotation(Enumerated.class).value()
        );

        assertFalse(updatedAt.nullable());
        assertEquals("updated_at", updatedAt.name());
    }

    @Test
    void entityExposesReadOnlyPreferenceValues() {
        LocalDateTime updatedAt = LocalDateTime.parse("2026-12-22T10:15:30");
        UserPreference preference = new UserPreference(
                7L,
                Language.FR,
                "Africa/Casablanca",
                DateDisplayFormat.DMY_SLASH,
                NumberDisplayFormat.SPACE_COMMA,
                updatedAt
        );

        assertEquals(7L, preference.getUserId());
        assertEquals(Language.FR, preference.getLanguage());
        assertEquals("Africa/Casablanca", preference.getTimeZone());
        assertEquals(DateDisplayFormat.DMY_SLASH, preference.getDateFormat());
        assertEquals(NumberDisplayFormat.SPACE_COMMA, preference.getNumberFormat());
        assertEquals(updatedAt, preference.getUpdatedAt());

        for (String forbiddenSetter : new String[]{
                "setLanguage",
                "setTimeZone",
                "setDateFormat",
                "setNumberFormat",
                "setUpdatedAt"
        }) {
            assertThrows(
                    NoSuchMethodException.class,
                    () -> findMethod(forbiddenSetter)
            );
        }
    }

    private static Method findMethod(String name) throws NoSuchMethodException {
        for (Method method : UserPreference.class.getDeclaredMethods()) {
            if (method.getName().equals(name)) {
                return method;
            }
        }
        throw new NoSuchMethodException(name);
    }

    private static Column column(String fieldName) throws NoSuchFieldException {
        return field(fieldName).getAnnotation(Column.class);
    }

    private static java.lang.reflect.Field field(String fieldName)
            throws NoSuchFieldException {

        return UserPreference.class.getDeclaredField(fieldName);
    }
}
