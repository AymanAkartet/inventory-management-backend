package com.ayman.inventorymanagementsystem.config;

import com.ayman.inventorymanagementsystem.CapturedLogs;
import com.ayman.inventorymanagementsystem.security.JwtTestSupport;
import com.ayman.inventorymanagementsystem.security.RestAccessDeniedHandler;
import com.ayman.inventorymanagementsystem.security.RestAuthenticationEntryPoint;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SecurityConfigurationTest {

    @Test
    void corsConfigurationSourceAllowsOnlyExactConfiguredOrigins() {
        AppCorsProperties properties = new AppCorsProperties(
                "http://localhost:5173, https://app.example.com"
        );
        CorsConfigurationSource source =
                new SecurityConfiguration(properties).corsConfigurationSource();
        CorsConfiguration configuration =
                source.getCorsConfiguration(corsRequest());

        assertThat(configuration).isNotNull();
        assertThat(configuration.getAllowedOrigins())
                .containsExactly(
                        "http://localhost:5173",
                        "https://app.example.com"
                );
        assertThat(configuration.getAllowedOriginPatterns()).isNullOrEmpty();
        assertThat(configuration.getAllowedOrigins()).doesNotContain("*");

        assertThat(configuration.checkOrigin("http://localhost:5173"))
                .isEqualTo("http://localhost:5173");
        assertThat(configuration.checkOrigin("https://app.example.com"))
                .isEqualTo("https://app.example.com");

        for (String disallowed : List.of(
                "https://evil.example.com",
                "http://localhost:5173.evil.example.com",
                "https://app.example.com.evil.example.com",
                "http://app.example.com",
                "https://app.example.com:8443",
                "null",
                "",
                "*")) {

            assertThat(configuration.checkOrigin(disallowed))
                    .as("Origin: %s", disallowed)
                    .isNull();
        }
    }

    @Test
    void defaultLocalhostOriginRemainsAllowed() {
        AppCorsProperties properties =
                new AppCorsProperties("http://localhost:5173");
        CorsConfigurationSource source =
                new SecurityConfiguration(properties).corsConfigurationSource();
        CorsConfiguration configuration =
                source.getCorsConfiguration(corsRequest());

        assertThat(configuration).isNotNull();
        assertThat(configuration.getAllowedOrigins())
                .containsExactly("http://localhost:5173");
        assertThat(configuration.checkOrigin("http://localhost:5173"))
                .isEqualTo("http://localhost:5173");
        assertThat(configuration.checkOrigin("http://localhost:5174"))
                .isNull();
    }

    @Test
    void corsConfigurationSupportsOnlyApprovedMethodsHeadersAndNoCredentials() {
        CorsConfigurationSource source = new SecurityConfiguration(
                new AppCorsProperties("http://localhost:5173")
        ).corsConfigurationSource();
        CorsConfiguration configuration =
                source.getCorsConfiguration(corsRequest());

        assertThat(configuration).isNotNull();
        assertThat(configuration.getAllowedMethods())
                .containsExactlyInAnyOrder(
                        "GET",
                        "HEAD",
                        "POST",
                        "PUT",
                        "DELETE"
                );
        assertThat(configuration.getAllowedHeaders())
                .containsExactlyInAnyOrder(
                        "Authorization",
                        "Content-Type",
                        "Accept"
                );
        assertThat(configuration.getAllowCredentials()).isFalse();
        assertThat(configuration.getMaxAge()).isEqualTo(3600L);

        for (HttpMethod allowedMethod : List.of(
                HttpMethod.GET,
                HttpMethod.HEAD,
                HttpMethod.POST,
                HttpMethod.PUT,
                HttpMethod.DELETE)) {

            assertThat(configuration.checkHttpMethod(allowedMethod))
                    .as("Method: %s", allowedMethod)
                    .isNotNull();
        }

        for (HttpMethod rejectedMethod : List.of(
                HttpMethod.PATCH,
                HttpMethod.OPTIONS,
                HttpMethod.TRACE)) {

            assertThat(configuration.checkHttpMethod(rejectedMethod))
                    .as("Method: %s", rejectedMethod)
                    .isNull();
        }

        assertThat(configuration.checkHeaders(List.of(
                "Authorization",
                "Content-Type",
                "Accept"
        ))).containsExactlyInAnyOrder(
                "Authorization",
                "Content-Type",
                "Accept"
        );
        assertThat(configuration.checkHeaders(List.of("X-Custom")))
                .isNull();
        assertThat(configuration.checkHeaders(List.of(
                "Authorization",
                "X-Custom"
        ))).containsExactly("Authorization");
    }

    @Test
    void securityErrorResponsesUseExactApprovedBodiesWithoutLeakingDetails()
            throws Exception {

        try (CapturedLogs logs = new CapturedLogs()) {
            MockHttpServletResponse unauthorizedResponse =
                    new MockHttpServletResponse();
            new RestAuthenticationEntryPoint().commence(
                    new MockHttpServletRequest(),
                    unauthorizedResponse,
                    new InsufficientAuthenticationException(
                            "sensitive authentication detail"
                    )
            );

            assertThat(unauthorizedResponse.getStatus()).isEqualTo(401);
            assertThat(unauthorizedResponse.getContentAsString())
                    .isEqualTo("{\"status\":401,\"message\":\"Unauthorized\"}");
            assertThat(unauthorizedResponse.getContentType())
                    .startsWith("application/json");
            assertThat(unauthorizedResponse.getCharacterEncoding())
                    .isEqualToIgnoringCase("UTF-8");
            assertThat(unauthorizedResponse.getContentAsString())
                    .doesNotContain(
                            "sensitive authentication detail",
                            JwtTestSupport.ENCODED_SECRET
                    );

            MockHttpServletResponse forbiddenResponse =
                    new MockHttpServletResponse();
            new RestAccessDeniedHandler().handle(
                    new MockHttpServletRequest(),
                    forbiddenResponse,
                    new AccessDeniedException("sensitive access detail")
            );

            assertThat(forbiddenResponse.getStatus()).isEqualTo(403);
            assertThat(forbiddenResponse.getContentAsString())
                    .isEqualTo("{\"status\":403,\"message\":\"Forbidden\"}");
            assertThat(forbiddenResponse.getContentType())
                    .startsWith("application/json");
            assertThat(forbiddenResponse.getCharacterEncoding())
                    .isEqualToIgnoringCase("UTF-8");
            assertThat(forbiddenResponse.getContentAsString())
                    .doesNotContain(
                            "sensitive access detail",
                            JwtTestSupport.ENCODED_SECRET
                    );

            assertThat(logs.messages()).doesNotContain(
                    "sensitive authentication detail",
                    "sensitive access detail",
                    JwtTestSupport.ENCODED_SECRET
            );
        }
    }

    private static MockHttpServletRequest corsRequest() {
        MockHttpServletRequest request =
                new MockHttpServletRequest("GET", "/api/products");
        request.addHeader(HttpHeaders.ORIGIN, "https://app.example.com");
        return request;
    }
}
