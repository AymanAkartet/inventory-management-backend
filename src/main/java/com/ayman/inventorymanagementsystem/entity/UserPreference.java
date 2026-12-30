package com.ayman.inventorymanagementsystem.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

@Entity
@Table(name = "user_preferences", schema = "public")
public class UserPreference {

    @Id
    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "language", length = 8)
    private Language language;

    @Column(name = "time_zone", length = 64)
    private String timeZone;

    @Enumerated(EnumType.STRING)
    @Column(name = "date_format", length = 16)
    private DateDisplayFormat dateFormat;

    @Enumerated(EnumType.STRING)
    @Column(name = "number_format", length = 16)
    private NumberDisplayFormat numberFormat;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public UserPreference() {
    }

    public UserPreference(
            Long userId,
            Language language,
            String timeZone,
            DateDisplayFormat dateFormat,
            NumberDisplayFormat numberFormat,
            LocalDateTime updatedAt) {

        this.userId = userId;
        this.language = language;
        this.timeZone = timeZone;
        this.dateFormat = dateFormat;
        this.numberFormat = numberFormat;
        this.updatedAt = updatedAt;
    }

    public Long getUserId() {
        return userId;
    }

    public Language getLanguage() {
        return language;
    }

    public String getTimeZone() {
        return timeZone;
    }

    public DateDisplayFormat getDateFormat() {
        return dateFormat;
    }

    public NumberDisplayFormat getNumberFormat() {
        return numberFormat;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    @Override
    public String toString() {
        return "UserPreference{" +
                "userId=" + userId +
                ", language=" + language +
                ", timeZone='" + timeZone + '\'' +
                ", dateFormat=" + dateFormat +
                ", numberFormat=" + numberFormat +
                ", updatedAt=" + updatedAt +
                '}';
    }
}
