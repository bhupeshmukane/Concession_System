package com.railway.concessionsystem.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Fired whenever an unauthenticated request hits an endpoint that requires
 * authentication. Replaces Spring's default HTML/redirect behaviour with
 * the standardized JSON error envelope (Phase 16 / Phase 5).
 */
@Component
public class JwtAuthenticationEntryPoint implements AuthenticationEntryPoint {

    @Override
    public void commence(HttpServletRequest request,
                          HttpServletResponse response,
                          AuthenticationException authException) throws IOException {

        JwtAuthenticationFilter.writeJsonError(
                response,
                HttpServletResponse.SC_UNAUTHORIZED,
                "Unauthorized",
                "A valid Bearer token is required to access this resource."
        );
    }
}
