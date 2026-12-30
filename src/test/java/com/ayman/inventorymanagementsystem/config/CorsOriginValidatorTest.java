package com.ayman.inventorymanagementsystem.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CorsOriginValidatorTest {

    private static final String PROPERTY_NAME = "APP_CORS_ALLOWED_ORIGINS";

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(CorsPropertiesConfiguration.class);

    @Test
    void parsesCommaSeparatedOriginsAndTrimsEveryEntry() {
        List<String> origins = CorsOriginValidator.parseAndValidate(
                "  http://localhost:5173 ,\thttps://example.com , http://127.0.0.1:8080 \n");

        assertThat(origins).containsExactly(
                "http://localhost:5173",
                "https://example.com",
                "http://127.0.0.1:8080"
        );
    }

    @Test
    void canonicalizesSchemeHostDefaultPortsAndDuplicates() {
        List<String> origins = CorsOriginValidator.parseAndValidate(
                "HTTPS://EXAMPLE.COM:443, HTTP://LOCALHOST:80, "
                        + "http://LocalHost:5173, http://[2001:DB8::1]:80, "
                        + "https://Example.com:8443, https://example.com");

        assertThat(origins).containsExactly(
                "https://example.com",
                "http://localhost",
                "http://localhost:5173",
                "http://[2001:db8::1]",
                "https://example.com:8443"
        );
    }

    @Test
    void rejectsMissingBlankAndEmptyOriginEntries() {
        List<String> invalidValues = List.of(
                "",
                "   ",
                ",",
                ",http://localhost:5173",
                "http://localhost:5173,",
                "http://localhost:5173,   ",
                "http://localhost:5173,,http://localhost:3000"
        );

        for (String invalidValue : invalidValues) {
            assertRejected(invalidValue);
        }
        assertRejected(null);
    }

    @Test
    void rejectsOriginsWithoutAbsoluteHttpOrHttpsScheme() {
        List<String> invalidValues = List.of(
                "localhost:5173",
                "//localhost:5173",
                "ftp://example.com",
                "ws://example.com",
                "file:///tmp",
                "http:localhost:5173",
                "mailto:admin@example.com",
                "javascript:alert(1)"
        );

        for (String invalidValue : invalidValues) {
            assertRejected(invalidValue);
        }
    }

    @Test
    void rejectsPathsTrailingSlashesQueriesAndFragments() {
        List<String> invalidValues = List.of(
                "http://localhost:5173/",
                "http://localhost:5173/app",
                "https://example.com/api/",
                "http://localhost:5173?foo=bar",
                "http://localhost:5173?",
                "http://localhost:5173#fragment",
                "http://localhost:5173#",
                "http://localhost:5173/path?foo=bar#fragment"
        );

        for (String invalidValue : invalidValues) {
            assertRejected(invalidValue);
        }
    }

    @Test
    void rejectsUserInformation() {
        List<String> invalidValues = List.of(
                "http://user@localhost:5173",
                "http://user:password@localhost:5173",
                "https://@example.com",
                "http://user%40host@example.com"
        );

        for (String invalidValue : invalidValues) {
            assertRejected(invalidValue);
        }
    }

    @Test
    void rejectsWildcardOrigins() {
        List<String> invalidValues = List.of(
                "*",
                "*://localhost:5173",
                "http://*",
                "http://*.example.com",
                "https://example.com:*",
                "http://localhost:5173,*"
        );

        for (String invalidValue : invalidValues) {
            assertRejected(invalidValue);
        }
    }

    @Test
    void rejectsMalformedOriginsInvalidHostsAndInvalidPorts() {
        List<String> invalidValues = List.of(
                "not an origin",
                "://localhost",
                "http://",
                "http:///path",
                "http://:5173",
                "http://localhost:",
                "http://localhost:abc",
                "http://localhost:-1",
                "http://localhost:+80",
                "http://localhost:0",
                "http://localhost:65536",
                "http://localhost:999999",
                "http://exa mple.com",
                "http://exa_mple.com",
                "http://-bad.example",
                "http://bad..example",
                "http://[::1",
                "http://[not-ipv6]",
                "http://local\nhost:5173"
        );

        for (String invalidValue : invalidValues) {
            assertRejected(invalidValue);
        }
    }

    @Test
    void bindsValidatedOriginsFromConfiguredProperty() {
        contextRunner
                .withPropertyValues(
                        "app.cors.allowed-origins= http://localhost:5173 , "
                                + "HTTPS://EXAMPLE.COM:443 ")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    AppCorsProperties properties =
                            context.getBean(AppCorsProperties.class);

                    assertThat(properties.getAllowedOrigins()).containsExactly(
                            "http://localhost:5173",
                            "https://example.com"
                    );
                });
    }

    @Test
    void rejectsWildcardConfiguredPropertyDuringBinding() {
        contextRunner
                .withPropertyValues("app.cors.allowed-origins=https://*.example.com")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .hasStackTraceContaining(PROPERTY_NAME);
                });
    }

    private static void assertRejected(String rawOrigins) {
        assertThatThrownBy(() -> CorsOriginValidator.parseAndValidate(rawOrigins))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(PROPERTY_NAME);
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(AppCorsProperties.class)
    static class CorsPropertiesConfiguration {
    }
}
