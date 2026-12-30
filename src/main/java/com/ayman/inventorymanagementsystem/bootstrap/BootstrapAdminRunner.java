package com.ayman.inventorymanagementsystem.bootstrap;

import com.ayman.inventorymanagementsystem.config.BootstrapAdminProperties;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
public class BootstrapAdminRunner implements ApplicationRunner {

    static final String USERNAME_ENV = "APP_BOOTSTRAP_ADMIN_USERNAME";
    static final String EMAIL_ENV = "APP_BOOTSTRAP_ADMIN_EMAIL";
    static final String PASSWORD_ENV = "APP_BOOTSTRAP_ADMIN_PASSWORD";
    static final String FULL_NAME_ENV = "APP_BOOTSTRAP_ADMIN_FULL_NAME";

    private final BootstrapAdminProperties properties;
    private final BootstrapAdminService bootstrapAdminService;

    public BootstrapAdminRunner(
            BootstrapAdminProperties properties,
            BootstrapAdminService bootstrapAdminService) {

        this.properties = properties;
        this.bootstrapAdminService = bootstrapAdminService;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (allFieldsBlank()) {
            return;
        }

        List<String> missingEnvironmentVariables = missingEnvironmentVariables();
        if (!missingEnvironmentVariables.isEmpty()) {
            throw new IllegalStateException(
                    "Bootstrap admin configuration is incomplete; "
                            + "missing environment variables: "
                            + String.join(", ", missingEnvironmentVariables));
        }

        bootstrapAdminService.bootstrapAdmin(properties);
    }

    private boolean allFieldsBlank() {
        return isBlank(properties.getUsername())
                && isBlank(properties.getEmail())
                && isBlank(properties.getPassword())
                && isBlank(properties.getFullName());
    }

    private List<String> missingEnvironmentVariables() {
        List<String> missing = new ArrayList<>();

        if (isBlank(properties.getUsername())) {
            missing.add(USERNAME_ENV);
        }
        if (isBlank(properties.getEmail())) {
            missing.add(EMAIL_ENV);
        }
        if (isBlank(properties.getPassword())) {
            missing.add(PASSWORD_ENV);
        }
        if (isBlank(properties.getFullName())) {
            missing.add(FULL_NAME_ENV);
        }

        return missing;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
