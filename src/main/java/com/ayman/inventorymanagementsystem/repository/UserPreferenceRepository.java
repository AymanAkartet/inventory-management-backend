package com.ayman.inventorymanagementsystem.repository;

import com.ayman.inventorymanagementsystem.entity.UserPreference;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;

public interface UserPreferenceRepository
        extends Repository<UserPreference, Long> {

    @Query("""
            SELECT p FROM UserPreference p
            WHERE p.userId = :userId
            """)
    Optional<UserPreference> findForUser(@Param("userId") Long userId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            INSERT INTO public.user_preferences
                (user_id, language, time_zone, date_format, number_format, updated_at)
            VALUES
                (:userId,
                 CAST(:language AS VARCHAR),
                 CAST(:timeZone AS VARCHAR),
                 CAST(:dateFormat AS VARCHAR),
                 CAST(:numberFormat AS VARCHAR),
                 :updatedAt)
            ON CONFLICT (user_id) DO UPDATE
            SET language = EXCLUDED.language,
                time_zone = EXCLUDED.time_zone,
                date_format = EXCLUDED.date_format,
                number_format = EXCLUDED.number_format,
                updated_at = EXCLUDED.updated_at
            """, nativeQuery = true)
    int upsertForUser(
            @Param("userId") Long userId,
            @Param("language") String language,
            @Param("timeZone") String timeZone,
            @Param("dateFormat") String dateFormat,
            @Param("numberFormat") String numberFormat,
            @Param("updatedAt") LocalDateTime updatedAt);
}
