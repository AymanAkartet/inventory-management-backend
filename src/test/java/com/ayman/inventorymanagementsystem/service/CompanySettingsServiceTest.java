package com.ayman.inventorymanagementsystem.service;

import com.ayman.inventorymanagementsystem.dto.CompanyLanguageRequest;
import com.ayman.inventorymanagementsystem.dto.CompanyLanguageResponse;
import com.ayman.inventorymanagementsystem.entity.Language;
import com.ayman.inventorymanagementsystem.entity.RegionalSettings;
import com.ayman.inventorymanagementsystem.repository.RegionalSettingsRepository;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CompanySettingsServiceTest {

    private RegionalSettingsRepository regionalSettingsRepository;
    private CompanySettingsService service;

    @BeforeEach
    void setUp() {
        regionalSettingsRepository = mock(RegionalSettingsRepository.class);
        service = new CompanySettingsService(regionalSettingsRepository);
    }

    @Test
    void getCompanyLanguageReturnsStoredLanguageAndDerivedDirectionForAllLanguages() {
        for (Language language : Language.values()) {
            when(regionalSettingsRepository.findById((short) 1))
                    .thenReturn(Optional.of(
                            new RegionalSettings((short) 1, language)
                    ));
            clearInvocations(regionalSettingsRepository);

            CompanyLanguageResponse response = service.getCompanyLanguage();

            assertThat(response.language()).isEqualTo(language);
            assertThat(response.direction()).isEqualTo(language.getDirection());
            verify(regionalSettingsRepository).findById((short) 1);
            verify(regionalSettingsRepository, never())
                    .findByIdForUpdate((short) 1);
            verify(regionalSettingsRepository, never()).updateLanguage(anyString());
        }
    }

    @Test
    void getCompanyLanguageRejectsMissingSingletonRowWithControlledConfigurationError() {
        when(regionalSettingsRepository.findById((short) 1))
                .thenReturn(Optional.empty());
        clearInvocations(regionalSettingsRepository);

        assertResponseStatus(
                service::getCompanyLanguage,
                500,
                CompanySettingsService.CONFIGURATION_ERROR_MESSAGE
        );

        verify(regionalSettingsRepository, never())
                .findByIdForUpdate((short) 1);
        verify(regionalSettingsRepository, never()).updateLanguage(anyString());
    }

    @Test
    void getCompanyLanguageRejectsNullStoredLanguageWithControlledConfigurationError() {
        when(regionalSettingsRepository.findById((short) 1))
                .thenReturn(Optional.of(new RegionalSettings((short) 1, null)));
        clearInvocations(regionalSettingsRepository);

        assertResponseStatus(
                service::getCompanyLanguage,
                500,
                CompanySettingsService.CONFIGURATION_ERROR_MESSAGE
        );
    }

    @Test
    void updateCompanyLanguageUpdatesEachSupportedLanguageAndDerivesDirection() {
        for (Language language : Language.values()) {
            when(regionalSettingsRepository.findByIdForUpdate((short) 1))
                    .thenReturn(Optional.of(
                            new RegionalSettings((short) 1, Language.EN)
                    ));
            when(regionalSettingsRepository.updateLanguage(language.name()))
                    .thenReturn(1);
            clearInvocations(regionalSettingsRepository);

            CompanyLanguageResponse response =
                    service.updateCompanyLanguage(
                            new CompanyLanguageRequest(language)
                    );

            assertThat(response.language()).isEqualTo(language);
            assertThat(response.direction()).isEqualTo(language.getDirection());
            verify(regionalSettingsRepository).findByIdForUpdate((short) 1);
            verify(regionalSettingsRepository).updateLanguage(language.name());
            verify(regionalSettingsRepository, never()).findById((short) 1);
        }
    }

    @Test
    void updateCompanyLanguageRejectsMissingSingletonRowWithoutUpdate() {
        when(regionalSettingsRepository.findByIdForUpdate((short) 1))
                .thenReturn(Optional.empty());
        clearInvocations(regionalSettingsRepository);

        assertResponseStatus(
                () -> service.updateCompanyLanguage(
                        new CompanyLanguageRequest(Language.TR)
                ),
                500,
                CompanySettingsService.CONFIGURATION_ERROR_MESSAGE
        );

        verify(regionalSettingsRepository).findByIdForUpdate((short) 1);
        verify(regionalSettingsRepository, never()).updateLanguage(anyString());
    }

    @Test
    void updateCompanyLanguageRejectsUnexpectedUpdateCount() {
        when(regionalSettingsRepository.findByIdForUpdate((short) 1))
                .thenReturn(Optional.of(
                        new RegionalSettings((short) 1, Language.EN)
                ));
        when(regionalSettingsRepository.updateLanguage("AR")).thenReturn(0);
        clearInvocations(regionalSettingsRepository);

        assertResponseStatus(
                () -> service.updateCompanyLanguage(
                        new CompanyLanguageRequest(Language.AR)
                ),
                500,
                CompanySettingsService.CONFIGURATION_ERROR_MESSAGE
        );

        verify(regionalSettingsRepository).updateLanguage("AR");
    }

    @Test
    void updateCompanyLanguageRejectsMissingRequestOrLanguageWithSafe400() {
        assertResponseStatus(
                () -> service.updateCompanyLanguage(null),
                400,
                "Invalid language"
        );
        assertResponseStatus(
                () -> service.updateCompanyLanguage(
                        new CompanyLanguageRequest(null)
                ),
                400,
                "Invalid language"
        );

        verifyNoInteractions(regionalSettingsRepository);
    }

    private static void assertResponseStatus(
            ThrowingCallable callable,
            int expectedStatus,
            String expectedReason) {

        assertThatThrownBy(callable)
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(exception -> {
                    ResponseStatusException responseException =
                            (ResponseStatusException) exception;
                    assertThat(responseException.getStatusCode().value())
                            .isEqualTo(expectedStatus);
                    assertThat(responseException.getReason())
                            .isEqualTo(expectedReason);
                    assertThat(responseException.getCause()).isNull();
                });
    }
}
