package com.ayman.inventorymanagementsystem.service;

import com.ayman.inventorymanagementsystem.dto.CompanyLanguageRequest;
import com.ayman.inventorymanagementsystem.dto.CompanyLanguageResponse;
import com.ayman.inventorymanagementsystem.entity.Language;
import com.ayman.inventorymanagementsystem.entity.RegionalSettings;
import com.ayman.inventorymanagementsystem.repository.RegionalSettingsRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class CompanySettingsService {

    static final String CONFIGURATION_ERROR_MESSAGE =
            "Company default language is not configured";
    private static final String INVALID_LANGUAGE_MESSAGE = "Invalid language";
    private static final short REGIONAL_SETTINGS_ID = 1;
    private static final int SINGLETON_ROW_COUNT = 1;

    private final RegionalSettingsRepository regionalSettingsRepository;

    public CompanySettingsService(
            RegionalSettingsRepository regionalSettingsRepository) {

        this.regionalSettingsRepository = regionalSettingsRepository;
    }

    @Transactional(readOnly = true)
    public CompanyLanguageResponse getCompanyLanguage() {
        RegionalSettings settings = regionalSettingsRepository
                .findById(REGIONAL_SETTINGS_ID)
                .orElseThrow(CompanySettingsService::configurationError);
        Language language = settings.getLanguage();

        if (language == null) {
            throw configurationError();
        }

        return CompanyLanguageResponse.from(language);
    }

    @Transactional
    public CompanyLanguageResponse updateCompanyLanguage(
            CompanyLanguageRequest request) {

        Language language = validateRequest(request);
        regionalSettingsRepository.findByIdForUpdate(REGIONAL_SETTINGS_ID)
                .orElseThrow(CompanySettingsService::configurationError);

        int updatedRows =
                regionalSettingsRepository.updateLanguage(language.name());
        if (updatedRows != SINGLETON_ROW_COUNT) {
            throw configurationError();
        }

        return CompanyLanguageResponse.from(language);
    }

    private static Language validateRequest(CompanyLanguageRequest request) {
        if (request == null || request.language() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    INVALID_LANGUAGE_MESSAGE
            );
        }

        return request.language();
    }

    private static ResponseStatusException configurationError() {
        return new ResponseStatusException(
                HttpStatus.INTERNAL_SERVER_ERROR,
                CONFIGURATION_ERROR_MESSAGE
        );
    }
}
