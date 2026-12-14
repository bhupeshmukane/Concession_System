package com.railway.concessionsystem.security;

import com.railway.concessionsystem.repository.StaffRepository;
import com.railway.concessionsystem.repository.StudentRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;

/**
 * Runs once per request. Extracts "Authorization: Bearer <token>", validates
 * it, and - if valid - re-loads the underlying Staff/Student row fresh from
 * the DB (not just trusting stale JWT claims) so that a deactivated student
 * or a deleted staff account is rejected immediately even with a
 * still-unexpired token.
 *
 * Requests with no/invalid token simply proceed with an empty SecurityContext;
 * SecurityConfig + @PreAuthorize on individual endpoints decide whether that's
 * acceptable (public endpoints) or gets a 401 from JwtAuthenticationEntryPoint.
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String HEADER = "Authorization";
    private static final String PREFIX = "Bearer ";

    private final JwtUtil jwtUtil;
    private final StaffRepository staffRepository;
    private final StudentRepository studentRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public JwtAuthenticationFilter(JwtUtil jwtUtil,
                                    StaffRepository staffRepository,
                                    StudentRepository studentRepository) {
        this.jwtUtil = jwtUtil;
        this.staffRepository = staffRepository;
        this.studentRepository = studentRepository;
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                     @NonNull HttpServletResponse response,
                                     @NonNull FilterChain filterChain)
            throws ServletException, IOException {

        String header = request.getHeader(HEADER);

        if (header == null || !header.startsWith(PREFIX)) {
            filterChain.doFilter(request, response);
            return;
        }

        String token = header.substring(PREFIX.length()).trim();

        try {
            if (!jwtUtil.isValidAccessToken(token)) {
                filterChain.doFilter(request, response);
                return;
            }

            String subject = jwtUtil.extractSubject(token);
            String role = jwtUtil.extractRole(token);

            AuthenticatedUser principal = reloadPrincipal(subject, role);

            if (principal == null || !principal.isEnabled()) {
                filterChain.doFilter(request, response);
                return;
            }

            UsernamePasswordAuthenticationToken authToken =
                    new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
            authToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));

            SecurityContextHolder.getContext().setAuthentication(authToken);

        } catch (Exception ex) {
            // Any parsing/signature/lookup failure => treat as unauthenticated,
            // never leak internals; let downstream security rules produce the 401/403.
            SecurityContextHolder.clearContext();
        }

        filterChain.doFilter(request, response);
    }

    private AuthenticatedUser reloadPrincipal(String subject, String role) {
        if (role == null) {
            return null;
        }

        // The role claim in the token only tells us "this is a staff-type
        // token, go look up a Staff row" - the ACTUAL role granted is
        // always recomputed fresh from the database (StaffRoleResolver),
        // never trusted from the token itself. Otherwise revoking admin
        // rights would only take effect once the admin's existing token
        // naturally expired, up to jwt.expiration later.
        if (role.equals("ROLE_STAFF") || role.equals("ROLE_ADMIN")) {
            return staffRepository.findByEmail(subject)
                    .map(staff -> new AuthenticatedUser(
                            staff.getEmail(), "", StaffRoleResolver.resolve(staff), true))
                    .orElse(null);
        }

        if (role.equals("ROLE_STUDENT")) {
            return studentRepository.findById(subject)
                    .map(student -> new AuthenticatedUser(
                            student.getId(),
                            "",
                            role,
                            Boolean.TRUE.equals(student.getIsActive())
                    ))
                    .orElse(null);
        }

        return null;
    }

    /**
     * Helper used by JwtAuthenticationEntryPoint / AccessDeniedHandler to
     * emit a consistent JSON error envelope without duplicating logic.
     */
    static void writeJsonError(HttpServletResponse response, int status, String error, String message)
            throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        Map<String, Object> body = Map.of(
                "success", false,
                "timestamp", Instant.now().toString(),
                "status", status,
                "error", error,
                "message", message
        );
        response.getWriter().write(new ObjectMapper().writeValueAsString(body));
    }
}
