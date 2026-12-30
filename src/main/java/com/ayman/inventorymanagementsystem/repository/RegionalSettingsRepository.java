package com.ayman.inventorymanagementsystem.repository;

import com.ayman.inventorymanagementsystem.entity.RegionalSettings;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface RegionalSettingsRepository
        extends Repository<RegionalSettings, Short> {

    Optional<RegionalSettings> findById(Short id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM RegionalSettings r WHERE r.id = :id")
    Optional<RegionalSettings> findByIdForUpdate(@Param("id") Short id);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            UPDATE public.regional_settings
            SET language = :language
            WHERE id = 1
            """, nativeQuery = true)
    int updateLanguage(@Param("language") String language);
}
