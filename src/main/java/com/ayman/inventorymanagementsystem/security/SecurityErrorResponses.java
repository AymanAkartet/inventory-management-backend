package com.ayman.inventorymanagementsystem.security;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

final class SecurityErrorResponses {

    private SecurityErrorResponses() {
    }

    static void write(
            HttpServletResponse response,
            int status,
            String body) throws IOException {

        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(body);
    }
}
