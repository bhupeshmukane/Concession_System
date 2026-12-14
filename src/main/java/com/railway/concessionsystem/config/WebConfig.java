package com.railway.concessionsystem.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * PHASE 1 CHANGE: SessionInterceptor removed entirely - authentication is now
 * handled exclusively by JwtAuthenticationFilter + SecurityConfig's
 * authorizeHttpRequests()/@PreAuthorize rules.
 *
 * PHASE 7 CHANGE: CORS is no longer configured here - see
 * SecurityConfig#corsConfigurationSource(), which is the single source of
 * truth so REST endpoints and static resources share one CORS policy
 * instead of two independently-maintained ones.
 *
 * This class now only wires static file serving for uploaded documents.
 * Access control for "/uploads/**" is enforced by Spring Security
 * (STAFF/ADMIN only) - see SecurityConfig.
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/uploads/**")
                .addResourceLocations("file:uploads/")
                .setCachePeriod(3600);
    }
}
