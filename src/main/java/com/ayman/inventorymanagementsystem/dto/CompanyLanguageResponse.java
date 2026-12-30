package com.ayman.inventorymanagementsystem.dto;

import com.ayman.inventorymanagementsystem.entity.Language;

public record CompanyLanguageResponse(
        Language language,
        String direction) {

    public CompanyLanguageResponse {
        if (language == null
                || direction == null
                || !language.getDirection().equals(direction)) {
            throw new IllegalArgumentException(
                    "Company language details are invalid"
            );
        }
    }

    public static CompanyLanguageResponse from(Language language) {
        if (language == null) {
            throw new IllegalArgumentException(
                    "Company language details are invalid"
            );
        }

        return new CompanyLanguageResponse(
                language,
                language.getDirection()
        );
    }
}
