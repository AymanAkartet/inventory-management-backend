package com.ayman.inventorymanagementsystem.dto;

import com.ayman.inventorymanagementsystem.entity.DateDisplayFormat;
import com.ayman.inventorymanagementsystem.entity.Language;
import com.ayman.inventorymanagementsystem.entity.NumberDisplayFormat;
import com.ayman.inventorymanagementsystem.entity.UserPreference;

import java.time.LocalDateTime;

public record PersonalRegionalPreferencesResponse(
        Language language,
        String timeZone,
        DateDisplayFormat dateFormat,
        NumberDisplayFormat numberFormat,
        LocalDateTime updatedAt) {

    public static PersonalRegionalPreferencesResponse empty() {
        return new PersonalRegionalPreferencesResponse(
                null,
                null,
                null,
                null,
                null
        );
    }

    public static PersonalRegionalPreferencesResponse from(
            UserPreference preference) {

        if (preference == null) {
            throw new IllegalArgumentException(
                    "Regional preference details are invalid"
            );
        }

        return new PersonalRegionalPreferencesResponse(
                preference.getLanguage(),
                preference.getTimeZone(),
                preference.getDateFormat(),
                preference.getNumberFormat(),
                preference.getUpdatedAt()
        );
    }
}
