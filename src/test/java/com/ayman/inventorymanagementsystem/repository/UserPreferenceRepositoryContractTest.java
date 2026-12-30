package com.ayman.inventorymanagementsystem.repository;

import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Reflection/annotation-level repository contract tests. These assertions
 * inspect method signatures and SQL text only; they neither execute SQL nor
 * prove PostgreSQL {@code ON CONFLICT} atomicity or runtime privileges.
 */
class UserPreferenceRepositoryContractTest {

    @Test
    void repositoryExtendsOnlyMinimalRepositoryAndExposesOnlyUserScopedMethods() {
        assertTrue(Repository.class.isAssignableFrom(
                UserPreferenceRepository.class
        ));
        assertFalse(CrudRepository.class.isAssignableFrom(
                UserPreferenceRepository.class
        ));
        assertFalse(JpaRepository.class.isAssignableFrom(
                UserPreferenceRepository.class
        ));

        Set<String> declaredMethodNames = Arrays.stream(
                        UserPreferenceRepository.class.getDeclaredMethods()
                )
                .map(Method::getName)
                .collect(Collectors.toSet());

        assertEquals(
                Set.of("findForUser", "upsertForUser"),
                declaredMethodNames
        );
    }

    @Test
    void findForUserAlwaysFiltersByBoundUserId() throws Exception {
        Method method = UserPreferenceRepository.class.getMethod(
                "findForUser",
                Long.class
        );

        Query query = method.getAnnotation(Query.class);
        Param param = method.getParameters()[0].getAnnotation(Param.class);

        assertNotNull(query);
        assertFalse(query.nativeQuery());
        assertNotNull(param);
        assertEquals("userId", param.value());
        assertEquals(Optional.class, method.getReturnType());

        String jpql = query.value().replaceAll("\\s+", " ").trim();
        assertTrue(jpql.contains("SELECT p FROM UserPreference p"));
        assertTrue(jpql.contains("WHERE p.userId = :userId"));
    }

    /**
     * Verifies the declared SQL contains a conflict target and never updates
     * {@code user_id}; no database execution is performed here.
     */
    @Test
    void upsertForUserSqlContractUsesConflictTargetAndNeverUpdatesUserId()
            throws Exception {
        Method method = UserPreferenceRepository.class.getMethod(
                "upsertForUser",
                Long.class,
                String.class,
                String.class,
                String.class,
                String.class,
                LocalDateTime.class
        );

        Modifying modifying = method.getAnnotation(Modifying.class);
        Query query = method.getAnnotation(Query.class);
        Parameter[] parameters = method.getParameters();

        assertNotNull(modifying);
        assertTrue(modifying.clearAutomatically());
        assertTrue(modifying.flushAutomatically());
        assertNotNull(query);
        assertTrue(query.nativeQuery());
        assertEquals(int.class, method.getReturnType());

        Map<String, String> paramNames = Arrays.stream(parameters)
                .filter(parameter -> parameter.isAnnotationPresent(Param.class))
                .collect(Collectors.toMap(
                        parameter -> parameter.getAnnotation(Param.class).value(),
                        Parameter::getName
                ));

        assertEquals(
                Set.of(
                        "userId",
                        "language",
                        "timeZone",
                        "dateFormat",
                        "numberFormat",
                        "updatedAt"
                ),
                paramNames.keySet()
        );

        String sql = query.value()
                .replaceAll("\\s+", " ")
                .trim();

        assertTrue(sql.contains("INSERT INTO public.user_preferences"));
        assertTrue(sql.contains(
                "(user_id, language, time_zone, date_format, number_format, updated_at)"
        ));
        assertTrue(sql.contains("ON CONFLICT (user_id) DO UPDATE"));
        assertTrue(sql.contains("SET language = EXCLUDED.language"));
        assertTrue(sql.contains("time_zone = EXCLUDED.time_zone"));
        assertTrue(sql.contains("date_format = EXCLUDED.date_format"));
        assertTrue(sql.contains("number_format = EXCLUDED.number_format"));
        assertTrue(sql.contains("updated_at = EXCLUDED.updated_at"));
        assertFalse(sql.contains("user_id = EXCLUDED.user_id"));
        assertFalse(sql.contains("SET user_id"));

        String updateClause = sql.substring(sql.indexOf("DO UPDATE"));
        assertFalse(updateClause.contains("user_id"));
    }
}
