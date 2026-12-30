package com.ayman.inventorymanagementsystem.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;

import java.io.IOException;

public class RestAccessDeniedHandler implements AccessDeniedHandler {

    private static final String BODY =
            "{\"status\":403,\"message\":\"Forbidden\"}";

    @Override
    public void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            AccessDeniedException accessDeniedException) throws IOException {

        SecurityErrorResponses.write(
                response,
                HttpServletResponse.SC_FORBIDDEN,
                BODY
        );
    }
}
