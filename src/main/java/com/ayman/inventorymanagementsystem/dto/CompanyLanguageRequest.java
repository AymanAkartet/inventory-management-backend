package com.ayman.inventorymanagementsystem.dto;

import com.ayman.inventorymanagementsystem.entity.Language;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotNull;
import tools.jackson.databind.annotation.JsonDeserialize;

@JsonIgnoreProperties(ignoreUnknown = true)
public record CompanyLanguageRequest(
        @JsonDeserialize(using = CompanyLanguageDeserializer.class)
        @NotNull(message = "Language is required")
        Language language) {
}
