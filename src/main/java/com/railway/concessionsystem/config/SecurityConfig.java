package com.railway.concessionsystem.config;

import java.util.List;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import com.railway.concessionsystem.security.CustomUserDetailsService;
import com.railway.concessionsystem.security.JwtAccessDeniedHandler;
import com.railway.concessionsystem.security.JwtAuthenticationEntryPoint;
import com.railway.concessionsystem.security.JwtAuthenticationFilter;

/**
 * Enterprise SecurityConfig - PHASE 1/2/6/7.
 *
 * - Stateless JWT auth (no HttpSession, no JSESSIONID cookie involved in auth decisions).
 * - Form login / HTTP Basic disabled.
 * - CORS centralized here (Phase 7) instead of scattered @CrossOrigin annotations.
 * - Baseline security headers (Phase 6). CSP is intentionally left OFF by default because
 *   this is an API-only backend serving a separately hosted React SPA; turning on a strict
 *   CSP here would have no effect on the SPA's own headers. A commented example is included
 *   for the day this backend also serves the built frontend behind Nginx.
 *
 * IMPORTANT DELIBERATE CHANGE: "/uploads/**" (Aadhar cards, caste certificates, previous
 * passes) was previously served with permitAll() via WebConfig's ResourceHandler - i.e.
 * anyone with a direct link could view a student's ID documents with zero authentication.
 * That is now restricted to STAFF/ADMIN. See "Breaking changes" in the summary.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity(prePostEnabled = true)
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final JwtAuthenticationEntryPoint jwtAuthenticationEntryPoint;
    private final JwtAccessDeniedHandler jwtAccessDeniedHandler;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter,
                           JwtAuthenticationEntryPoint jwtAuthenticationEntryPoint,
                           JwtAccessDeniedHandler jwtAccessDeniedHandler) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.jwtAuthenticationEntryPoint = jwtAuthenticationEntryPoint;
        this.jwtAccessDeniedHandler = jwtAccessDeniedHandler;
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {

        http
            // Stateless JWT API: CSRF protection is meaningless without cookie-based
            // session auth, and is the standard, OWASP-endorsed posture for Bearer-token APIs.
            .csrf(csrf -> csrf.disable())

            .cors(cors -> cors.configurationSource(corsConfigurationSource()))

            .sessionManagement(session -> session
                .sessionCreationPolicy(SessionCreationPolicy.STATELESS))

            .exceptionHandling(ex -> ex
                .authenticationEntryPoint(jwtAuthenticationEntryPoint)
                .accessDeniedHandler(jwtAccessDeniedHandler))

            .headers(headers -> {
                headers.frameOptions(frame -> frame.deny());                // Clickjacking
                headers.contentTypeOptions(contentType -> {});              // X-Content-Type-Options: nosniff
                // HSTS: Spring Security's headers() DSL includes HstsHeaderWriter
                // by default, which only emits Strict-Transport-Security on
                // requests it sees as secure (HTTPS). No extra config is needed
                // here - once Nginx terminates TLS and forwards
                // X-Forwarded-Proto/is-secure correctly (see Part 17 / Nginx
                // reverse-proxy notes), HSTS starts being sent automatically.
                headers.referrerPolicy(referrer -> referrer
                    .policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN));
                //headers.permissionsPolicy(permissions -> permissions
                    //.policy("geolocation=(), microphone=(), camera=()"));
                // PHASE 2 PART 5: this backend is an API-only JSON service (the
                // React app is served separately by Vite/Nginx), so the CSP here
                // mainly locks down Spring's own error pages and any directly-
                // opened file responses (PDFs from PrintController, documents
                // from /uploads/**) rather than the SPA itself. default-src
                // 'none' + frame-ancestors 'none' means nothing on this origin
                // can load sub-resources or be framed anywhere.
                //headers.contentSecurityPolicy(csp -> csp.policyDirectives(
                    //"default-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'"));
            })

            .authorizeHttpRequests(auth -> auth
                // Public: login/OTP endpoints only. Nothing else.
                .requestMatchers("/api/auth/**").permitAll()

                // CORS preflight must never be challenged for auth.
                .requestMatchers(org.springframework.http.HttpMethod.OPTIONS, "/**").permitAll()

                // PHASE 1 (FINAL HARDENING) - Actuator. Only health/info are
                // even exposed (see management.endpoints.web.exposure.include
                // in application.properties - every other actuator endpoint,
                // e.g. env/beans/shutdown, doesn't exist regardless of this
                // rule). Health is left publicly reachable (unauthenticated)
                // because load balancers / uptime monitors need a plain
                // 200/503 without holding a token - but it only ever returns
                // a bare UP/DOWN to them: full component detail requires
                // ADMIN via management.endpoint.health.show-details=
                // when-authorized + management.endpoint.health.roles=ADMIN,
                // which is enforced by Actuator itself using the same
                // SecurityContext this filter chain populates.
                .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                .requestMatchers("/actuator/**").hasRole("ADMIN")

                // Student ID / caste-certificate / Aadhar / previous-pass documents:
                // staff/admin only. Was previously fully public - see note above class.
                .requestMatchers("/uploads/**").hasAnyRole("STAFF", "ADMIN")

                // Everything else under /api/** requires a valid token; specific
                // role checks are enforced with @PreAuthorize on each controller
                // method (student-self endpoints vs staff-only endpoints live in
                // the same controllers, e.g. ApplicationController), which is more
                // precise than a single path-prefix rule for this codebase's routes.
                .requestMatchers("/api/**").authenticated()

                .anyRequest().authenticated()
            )

            .formLogin(form -> form.disable())
            .httpBasic(httpBasic -> httpBasic.disable())

            .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    // ==========================================================
    // CORS - centralized, replaces per-controller @CrossOrigin (Phase 7)
    // ==========================================================
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();

        configuration.setAllowedOriginPatterns(List.of(
            "http://localhost:3000",
            "http://localhost:3001",
            "http://localhost:5173",
            "http://192.168.0.11:3000",
            "http://192.168.0.11:5173",
            "http://59.164.65.197:3000"
            // Add the production domain here once assigned, e.g.:
            // "https://concession.ternaengg.ac.in"
        ));
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type", "Accept"));
        configuration.setExposedHeaders(List.of("Authorization"));
        // Credentials (cookies) are no longer part of the auth story now that
        // auth is Bearer-token based; kept false to avoid the CORS spec's
        // ban on combining allowCredentials(true) with wildcard-like patterns.
        configuration.setAllowCredentials(false);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    // ==========================================================
    // AUTHENTICATION INFRASTRUCTURE (Phase 1)
    // ==========================================================
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public DaoAuthenticationProvider authenticationProvider(CustomUserDetailsService userDetailsService,
                                                              PasswordEncoder passwordEncoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider();
        provider.setUserDetailsService(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        return provider;
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }
}