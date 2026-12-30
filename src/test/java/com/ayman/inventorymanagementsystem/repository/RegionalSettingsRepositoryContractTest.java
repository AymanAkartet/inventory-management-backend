package com.ayman.inventorymanagementsystem.repository;

import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Reflection/annotation-level repository contract tests. These assertions
 * inspect method signatures, lock annotations, and SQL text only; they neither
 * execute SQL nor prove PostgreSQL row-lock behavior or runtime privileges.
 */
class RegionalSettingsRepositoryContractTest {

    @Test
    void repositoryExtendsOnlyMinimalRepositoryAndExposesOnlySingletonMethods() {
        assertTrue(Repository.class.isAssignableFrom(
                RegionalSettingsRepository.class
        ));
        assertFalse(CrudRepository.class.isAssignableFrom(
                RegionalSettingsRepository.class
        ));
        assertFalse(JpaRepository.class.isAssignableFrom(
                RegionalSettingsRepository.class
        ));

        Set<String> declaredMethodNames = Arrays.stream(
                        RegionalSettingsRepository.class.getDeclaredMethods()
                )
                .map(Method::getName)
                .collect(Collectors.toSet());

        assertEquals(
                Set.of("findById", "findByIdForUpdate", "updateLanguage"),
                declaredMethodNames
        );
    }

    @Test
    void findByIdForUpdateLocksTheSingletonRowForUpdate() throws Exception {
        Method method = RegionalSettingsRepository.class.getMethod(
                "findByIdForUpdate",
                Short.class
        );

        Lock lock = method.getAnnotation(Lock.class);
        Query query = method.getAnnotation(Query.class);
        Param param = method.getParameters()[0].getAnnotation(Param.class);

        assertNotNull(lock);
        assertEquals(LockModeType.PESSIMISTIC_WRITE, lock.value());
        assertNotNull(query);
        assertFalse(query.nativeQuery());
        assertNotNull(param);
        assertEquals("id", param.value());
        assertEquals(Optional.class, method.getReturnType());

        String jpql = query.value().replaceAll("\\s+", " ").trim();
        assertTrue(jpql.contains("SELECT r FROM RegionalSettings r"));
        assertTrue(jpql.contains("WHERE r.id = :id"));
    }

    @Test
    void updateLanguageSqlUpdatesOnlyLanguageOnSingletonRowWithoutCreatingData()
            throws Exception {

        Method method = RegionalSettingsRepository.class.getMethod(
                "updateLanguage",
                String.class
        );

        Modifying modifying = method.getAnnotation(Modifying.class);
        Query query = method.getAnnotation(Query.class);
        Param param = method.getParameters()[0].getAnnotation(Param.class);

        assertNotNull(modifying);
        assertTrue(modifying.clearAutomatically());
        assertTrue(modifying.flushAutomatically());
        assertNotNull(query);
        assertTrue(query.nativeQuery());
        assertEquals(int.class, method.getReturnType());
        assertNotNull(param);
        assertEquals("language", param.value());

        String sql = query.value().replaceAll("\\s+", " ").trim();
        assertEquals(
                "UPDATE public.regional_settings "
                        + "SET language = :language WHERE id = 1",
                sql
        );
        assertFalse(sql.contains("time_zone"));
        assertFalse(sql.contains("date_format"));
        assertFalse(sql.contains("number_format"));
        assertFalse(sql.contains("updated_at"));
        assertFalse(sql.contains("updated_by"));
        assertFalse(sql.toUpperCase().contains("INSERT"));
        assertFalse(sql.toUpperCase().contains("DELETE"));
        assertFalse(sql.toUpperCase().contains("VALUES"));
    }
}
