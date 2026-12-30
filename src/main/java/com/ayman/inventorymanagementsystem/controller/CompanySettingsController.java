package com.ayman.inventorymanagementsystem.controller;

import com.ayman.inventorymanagementsystem.dto.CompanyLanguageRequest;
import com.ayman.inventorymanagementsystem.dto.CompanyLanguageResponse;
import com.ayman.inventorymanagementsystem.service.CompanySettingsService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/settings/company")
public class CompanySettingsController {

    private final CompanySettingsService companySettingsService;

    public CompanySettingsController(
            CompanySettingsService companySettingsService) {

        this.companySettingsService = companySettingsService;
    }

    @GetMapping("/language")
    public ResponseEntity<CompanyLanguageResponse> getCompanyLanguage() {
        return ResponseEntity.ok(
                companySettingsService.getCompanyLanguage()
        );
    }

    @PutMapping("/language")
    public ResponseEntity<CompanyLanguageResponse> updateCompanyLanguage(
            @Valid @RequestBody CompanyLanguageRequest request) {

        return ResponseEntity.ok(
                companySettingsService.updateCompanyLanguage(request)
        );
    }
}
