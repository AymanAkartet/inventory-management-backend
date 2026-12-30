package com.ayman.inventorymanagementsystem.repository;

import com.ayman.inventorymanagementsystem.entity.Role;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.lang.reflect.Method;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class UserRepositoryLockingContractTest {

    @Test
    void enabledRoleLockQueryUsesPessimisticWriteAndDeterministicOrder() throws Exception {
        Method method = UserRepository.class.getMethod(
                "findEnabledByRoleForUpdate",
                Role.class
        );

        Lock lock = method.getAnnotation(Lock.class);
        Query query = method.getAnnotation(Query.class);

        assertThat(lock).isNotNull();
        assertThat(lock.value()).isEqualTo(LockModeType.PESSIMISTIC_WRITE);
        assertThat(query).isNotNull();

        String jpql = query.value().replaceAll("\\s+", " ").trim();
        assertThat(jpql)
                .contains("SELECT u FROM AppUser u")
                .contains("u.role = :role")
                .contains("u.enabled = true")
                .contains("ORDER BY u.id ASC");
    }

    @Test
    void findByIdForUpdateUsesPessimisticWriteLock() throws Exception {
        Method method = UserRepository.class.getMethod(
                "findByIdForUpdate",
                Long.class
        );

        Lock lock = method.getAnnotation(Lock.class);
        Query query = method.getAnnotation(Query.class);

        assertThat(lock).isNotNull();
        assertThat(lock.value()).isEqualTo(LockModeType.PESSIMISTIC_WRITE);
        assertThat(query).isNotNull();
        assertThat(query.value().replaceAll("\\s+", " ").trim())
                .contains("SELECT u FROM AppUser u WHERE u.id = :id");
        assertThat(method.getReturnType()).isEqualTo(Optional.class);
    }
}
