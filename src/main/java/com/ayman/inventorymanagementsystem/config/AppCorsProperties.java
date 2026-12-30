package com.ayman.inventorymanagementsystem.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "app.cors")
public class AppCorsProperties {

    private final List<String> allowedOrigins;

    public AppCorsProperties(String allowedOrigins) {
        this.allowedOrigins = CorsOriginValidator.parseAndValidate(allowedOrigins);
    }

    public List<String> getAllowedOrigins() {
        return allowedOrigins;
    }
}
