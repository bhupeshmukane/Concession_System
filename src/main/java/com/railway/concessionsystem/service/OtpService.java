package com.railway.concessionsystem.service;

import com.railway.concessionsystem.model.Student;
import com.railway.concessionsystem.model.StudentOtp;
import com.railway.concessionsystem.repository.StudentOtpRepository;
import com.railway.concessionsystem.repository.StudentRepository;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

/**
 * PHASE 2 PART 2 - OTP SECURITY.
 *
 * - Expiry: 5 minutes (unchanged from Phase 1).
 * - Rate limit: max 3 OTP requests per student within a rolling 5-minute
 *   window (the pre-existing 30s resend cooldown is kept too, as a second,
 *   cheaper layer that also improves UX by explaining the wait).
 * - Verification: max 5 attempts per issued OTP; on the 5th failure the
 *   student is locked out of verification for 10 minutes.
 * - Replay prevention: a verified OTP can never be verified again
 *   (unchanged from Phase 1 - the `verified` flag already did this).
 * - Storage: OTP codes are now BCrypt-hashed at rest (same PasswordEncoder
 *   bean already used for staff passwords) - a DB read/leak no longer
 *   exposes a usable OTP.
 * - Nothing in this class ever logs the OTP value itself.
 */
@Service
public class OtpService {

    @Autowired
    private StudentOtpRepository otpRepository;

    @Autowired
    private StudentRepository studentRepository;

    @Autowired
    private EmailService emailService;

    @Autowired
    private AuditService auditService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private static final int OTP_EXPIRY_MINUTES = 5;
    private static final int RESEND_COOLDOWN_SECONDS = 30;
    private static final int MAX_REQUESTS_PER_WINDOW = 3;
    private static final int REQUEST_WINDOW_MINUTES = 5;
    private static final int MAX_VERIFY_ATTEMPTS = 5;
    private static final int VERIFY_LOCKOUT_MINUTES = 10;

    private final SecureRandom secureRandom = new SecureRandom();

    // =====================================================
    // GENERATE OTP
    // =====================================================
    public void generateAndSendOtp(String studentId) {

        Student student = studentRepository.findById(studentId)
                .orElseThrow(() -> new RuntimeException("Student not found"));

        if (student.getEmail() == null || student.getEmail().isBlank()) {
            throw new RuntimeException("Student email not found");
        }

        Optional<StudentOtp> latestOtpOpt =
                otpRepository.findTopByStudentIdOrderByIdDesc(studentId);

        // Layer 1: short resend cooldown (keeps accidental double-clicks from
        // burning through the rate-limit budget below).
        if (latestOtpOpt.isPresent()) {
            StudentOtp latest = latestOtpOpt.get();

            long secondsSinceLast =
                    ChronoUnit.SECONDS.between(latest.getCreatedAt(), LocalDateTime.now());

            if (secondsSinceLast < RESEND_COOLDOWN_SECONDS) {
                throw new RuntimeException(
                        "Please wait " + (RESEND_COOLDOWN_SECONDS - secondsSinceLast) +
                        " seconds before requesting a new OTP");
            }
        }

        // Layer 2: hard cap - max 3 requests per rolling 5-minute window.
        LocalDateTime windowStart = LocalDateTime.now().minusMinutes(REQUEST_WINDOW_MINUTES);
        long recentRequests = otpRepository.countByStudentIdAndCreatedAtAfter(studentId, windowStart);

        if (recentRequests >= MAX_REQUESTS_PER_WINDOW) {
            auditService.log("OTP_REQUEST_RATE_LIMITED", studentId, "STUDENT", studentId,
                    "Exceeded " + MAX_REQUESTS_PER_WINDOW + " OTP requests in " + REQUEST_WINDOW_MINUTES + " minutes");
            throw new RuntimeException(
                    "Too many OTP requests. Please try again in a few minutes.");
        }

        String otp = String.valueOf(100000 + secureRandom.nextInt(900000));

        StudentOtp studentOtp = new StudentOtp();
        studentOtp.setStudentId(studentId);
        studentOtp.setOtpCode(passwordEncoder.encode(otp)); // stored hashed, never plaintext
        studentOtp.setExpiryTime(LocalDateTime.now().plusMinutes(OTP_EXPIRY_MINUTES));
        studentOtp.setVerified(false);
        studentOtp.setCreatedAt(LocalDateTime.now());
        studentOtp.setVerifyAttempts(0);
        studentOtp.setLockedUntil(null);

        otpRepository.save(studentOtp);

        // Plaintext OTP goes ONLY to the student's registered email - never logged.
        emailService.sendOtpEmail(student.getEmail(), otp);
    }

    // =====================================================
    // VERIFY OTP
    // =====================================================
    public boolean verifyOtp(String studentId, String otpCode) {

        Optional<StudentOtp> latestOtpOpt = otpRepository.findTopByStudentIdOrderByIdDesc(studentId);

        if (latestOtpOpt.isEmpty()) {
            return false;
        }

        StudentOtp latestOtp = latestOtpOpt.get();

        // Locked out from repeated failed attempts.
        if (latestOtp.getLockedUntil() != null && latestOtp.getLockedUntil().isAfter(LocalDateTime.now())) {
            auditService.log("OTP_VERIFY_BLOCKED_LOCKED", studentId, "STUDENT", studentId,
                    "Verification attempted while locked out");
            return false;
        }

        // Replay prevention - an already-verified OTP can never be reused.
        if (latestOtp.getVerified()) {
            return false;
        }

        if (latestOtp.getExpiryTime().isBefore(LocalDateTime.now())) {
            return false;
        }

        boolean matches = passwordEncoder.matches(otpCode, latestOtp.getOtpCode());

        if (!matches) {
            int attempts = latestOtp.getVerifyAttempts() + 1;
            latestOtp.setVerifyAttempts(attempts);

            if (attempts >= MAX_VERIFY_ATTEMPTS) {
                latestOtp.setLockedUntil(LocalDateTime.now().plusMinutes(VERIFY_LOCKOUT_MINUTES));
                auditService.log("OTP_VERIFY_LOCKED", studentId, "STUDENT", studentId,
                        "Locked out after " + attempts + " failed verification attempts");
            }

            otpRepository.save(latestOtp);
            return false;
        }

        latestOtp.setVerified(true);
        otpRepository.save(latestOtp);

        return true;
    }
}
