package com.railway.concessionsystem.controller;

import com.railway.concessionsystem.dto.ApiResponseDTO;
import com.railway.concessionsystem.dto.auth.*;
import com.railway.concessionsystem.model.Staff;
import com.railway.concessionsystem.model.Student;
import com.railway.concessionsystem.repository.StaffRepository;
import com.railway.concessionsystem.repository.StudentRepository;
import com.railway.concessionsystem.security.AuthenticatedUser;
import com.railway.concessionsystem.security.JwtUtil;
import com.railway.concessionsystem.service.AuditService;
import com.railway.concessionsystem.service.LoginAttemptService;
import com.railway.concessionsystem.service.OtpService;

import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Optional;

/**
 * PHASE 1 - fully migrated off HttpSession to stateless JWT.
 *
 * Business logic preserved as-is:
 *  - Student: studentId -> DOB check -> OTP send -> OTP verify -> token issued only after OTP success.
 *  - Staff: email/password check (now routed through AuthenticationManager/DaoAuthenticationProvider
 *    instead of a manual passwordEncoder.matches() call, but the underlying check is identical).
 *
 * CORS is no longer declared per-controller (@CrossOrigin removed) - see
 * SecurityConfig#corsConfigurationSource() (Phase 7).
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    @Autowired
    private StudentRepository studentRepository;

    @Autowired
    private StaffRepository staffRepository;

    @Autowired
    private OtpService otpService;

    @Autowired
    private JwtUtil jwtUtil;

    @Autowired
    private AuthenticationManager authenticationManager;

    @Autowired
    private AuditService auditService;

    @Autowired
    private LoginAttemptService loginAttemptService;

    // =========================================================
    // 1. STUDENT REQUEST OTP (DOB VERIFIED FIRST)
    // =========================================================
    @PostMapping("/student/request-otp")
    public ResponseEntity<?> requestOtp(@Valid @RequestBody StudentOtpRequestDTO request) {

        Optional<Student> optionalStudent = studentRepository.findById(request.getStudentId());

        if (optionalStudent.isEmpty()) {
            auditService.log("OTP_REQUEST_FAILED", request.getStudentId(), "STUDENT",
                    request.getStudentId(), "Unknown student ID");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(new com.railway.concessionsystem.dto.ErrorResponseDTO(
                            401, "Unauthorized", "Invalid student ID or date of birth"));
        }

        Student student = optionalStudent.get();
        String dbDob = student.getDob().toString(); // always yyyy-MM-dd

        if (!dbDob.equals(request.getDob())) {
            auditService.log("OTP_REQUEST_FAILED", request.getStudentId(), "STUDENT",
                    request.getStudentId(), "DOB mismatch");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(new com.railway.concessionsystem.dto.ErrorResponseDTO(
                            401, "Unauthorized", "Invalid student ID or date of birth"));
        }

        otpService.generateAndSendOtp(request.getStudentId());
        auditService.log("OTP_REQUEST", request.getStudentId(), "STUDENT",
                request.getStudentId(), "OTP sent");

        return ResponseEntity.ok(ApiResponseDTO.<Void>of("OTP sent successfully", null));
    }

    // =========================================================
    // 2. STUDENT VERIFY OTP -> ISSUE JWT
    // =========================================================
    @PostMapping("/student/verify-otp")
    public ResponseEntity<?> verifyOtp(@Valid @RequestBody StudentVerifyOtpDTO request) {

        boolean valid = otpService.verifyOtp(request.getStudentId(), request.getOtp());

        if (!valid) {
            auditService.log("OTP_VERIFY_FAILED", request.getStudentId(), "STUDENT",
                    request.getStudentId(), "Invalid or expired OTP");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(new com.railway.concessionsystem.dto.ErrorResponseDTO(
                            401, "Unauthorized", "Invalid or expired OTP"));
        }

        Student student = studentRepository.findById(request.getStudentId())
                .orElseThrow(() -> new jakarta.persistence.EntityNotFoundException("Student not found"));

        String accessToken = jwtUtil.generateAccessToken(student.getId(), "ROLE_STUDENT");
        long expiresInSeconds = expiresInSeconds();

        auditService.log("LOGIN", student.getId(), "STUDENT", student.getId(), "Student logged in via OTP");

        LoginResponseDTO response = LoginResponseDTO.forStudent(
                accessToken, expiresInSeconds, new StudentSummaryDTO(student));

        return ResponseEntity.ok(ApiResponseDTO.of("Login successful", response));
    }

    // =========================================================
    // 3. STAFF LOGIN -> ISSUE JWT
    // =========================================================
    @PostMapping("/staff/login")
    public ResponseEntity<?> staffLogin(@Valid @RequestBody StaffLoginDTO credentials) {

        // Delegates to CustomUserDetailsService + BCryptPasswordEncoder via
        // DaoAuthenticationProvider. Throws BadCredentialsException/LockedException
        // on failure, handled centrally by GlobalExceptionHandler -> the SAME
        // generic 401 JSON either way (never reveals which reason applied).
        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(credentials.getEmail(), credentials.getPassword()));
        } catch (org.springframework.security.core.AuthenticationException ex) {
            loginAttemptService.recordFailure(credentials.getEmail());
            throw ex;
        }

        loginAttemptService.recordSuccess(credentials.getEmail());

        AuthenticatedUser principal = (AuthenticatedUser) authentication.getPrincipal();

        Staff staff = staffRepository.findByEmail(principal.getUsername())
                .orElseThrow(() -> new jakarta.persistence.EntityNotFoundException("Staff not found"));

        String accessToken = jwtUtil.generateAccessToken(staff.getEmail(), principal.getRole());
        long expiresInSeconds = expiresInSeconds();

        auditService.log("LOGIN", staff.getEmail(), "STAFF", staff.getEmail(), "Staff logged in");

        LoginResponseDTO response = LoginResponseDTO.forStaff(
                accessToken, expiresInSeconds, new StaffSummaryDTO(staff));

        return ResponseEntity.ok(ApiResponseDTO.of("Login successful", response));
    }

    // =========================================================
    // 4. GET CURRENT USER (derived from the Bearer token, not a session)
    // =========================================================
    @GetMapping("/me")
    public ResponseEntity<?> getCurrentUser(Authentication authentication) {

        if (authentication == null || !authentication.isAuthenticated()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(new com.railway.concessionsystem.dto.ErrorResponseDTO(
                            401, "Unauthorized", "Not authenticated"));
        }

        AuthenticatedUser principal = (AuthenticatedUser) authentication.getPrincipal();

        if ("ROLE_STUDENT".equals(principal.getRole())) {
            Student student = studentRepository.findById(principal.getUsername())
                    .orElseThrow(() -> new jakarta.persistence.EntityNotFoundException("Student not found"));
            return ResponseEntity.ok(ApiResponseDTO.of("OK",
                    LoginResponseDTO.forStudent(null, 0, new StudentSummaryDTO(student))));
        }

        Staff staff = staffRepository.findByEmail(principal.getUsername())
                .orElseThrow(() -> new jakarta.persistence.EntityNotFoundException("Staff not found"));
        return ResponseEntity.ok(ApiResponseDTO.of("OK",
                LoginResponseDTO.forStaff(null, 0, new StaffSummaryDTO(staff))));
    }

    // =========================================================
    // 5. LOGOUT
    // =========================================================
    // Stateless JWT has no server-side session to invalidate. The access
    // token remains cryptographically valid until it naturally expires;
    // the frontend is responsible for discarding it. This endpoint is kept
    // for API-contract compatibility and for audit logging of the logout
    // event. A server-side token-blacklist/short-lived-token + refresh-token
    // rotation strategy is the standard upgrade path - see "Remaining
    // recommendations" for details.
    @PostMapping("/logout")
    public ResponseEntity<?> logout(Authentication authentication) {
        if (authentication != null && authentication.isAuthenticated()) {
            AuthenticatedUser principal = (AuthenticatedUser) authentication.getPrincipal();
            String entityType = principal.getRole().replace("ROLE_", "");
            auditService.log("LOGOUT", principal.getUsername(), entityType,
                    principal.getUsername(), "User logged out");
        }
        return ResponseEntity.ok(ApiResponseDTO.<Void>of("Logout successful", null));
    }

    private long expiresInSeconds() {
        return java.util.concurrent.TimeUnit.MILLISECONDS.toSeconds(jwtUtil.getExpirationMillis());
    }
}
