package com.ayman.inventorymanagementsystem.dto;

import com.ayman.inventorymanagementsystem.entity.DateDisplayFormat;
import com.ayman.inventorymanagementsystem.entity.Language;
import com.ayman.inventorymanagementsystem.entity.NumberDisplayFormat;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.Size;

@JsonIgnoreProperties(ignoreUnknown = true)
public record PersonalRegionalPreferencesRequest(
        Language language,

        @Size(max = 64, message = "Time zone is too long")
        String timeZone,

        DateDisplayFormat dateFormat,

        NumberDisplayFormat numberFormat) {

    public PersonalRegionalPreferencesRequest {
        timeZone = timeZone == null ? null : timeZone.strip();
    }
}
