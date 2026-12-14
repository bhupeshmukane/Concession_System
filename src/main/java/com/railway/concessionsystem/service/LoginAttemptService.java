package com.railway.concessionsystem.service;

import com.railway.concessionsystem.model.Staff;
import com.railway.concessionsystem.repository.StaffRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * PHASE 2 PART 3 - LOGIN PROTECTION.
 *
 * Max 5 failed attempts -> 15 minute lock, auto-unlocked by the passage of
 * time (no separate unlock job needed - CustomUserDetailsService just checks
 * "is accountLockedUntil in the future" on every login attempt).
 *
 * Deliberately never returns whether an email exists (callers only pass in
 * an email that already came back from a completed authentication attempt,
 * successful or not) - this keeps the "don't reveal if an email exists"
 * requirement intact; AuthController's generic 401 message is unchanged
 * regardless of whether the account was missing, wrong-password, or locked.
 */
@Service
public class LoginAttemptService {

    private static final int MAX_ATTEMPTS = 5;
    private static final int LOCKOUT_MINUTES = 15;

    @Autowired
    private StaffRepository staffRepository;

    @Autowired
    private AuditService auditService;

    public void recordFailure(String email) {
        Optional<Staff> staffOpt = staffRepository.findByEmail(email);
        if (staffOpt.isEmpty()) {
            return; // nothing to lock; also avoids confirming/denying existence
        }

        Staff staff = staffOpt.get();
        int attempts = (staff.getFailedLoginAttempts() == null ? 0 : staff.getFailedLoginAttempts()) + 1;
        staff.setFailedLoginAttempts(attempts);

        if (attempts >= MAX_ATTEMPTS) {
            staff.setAccountLockedUntil(LocalDateTime.now().plusMinutes(LOCKOUT_MINUTES));
            auditService.log("STAFF_ACCOUNT_LOCKED", email, "STAFF", email,
                    "Locked after " + attempts + " failed login attempts");
        }

        staffRepository.save(staff);
    }

    public void recordSuccess(String email) {
        staffRepository.findByEmail(email).ifPresent(staff -> {
            if ((staff.getFailedLoginAttempts() != null && staff.getFailedLoginAttempts() > 0)
                    || staff.getAccountLockedUntil() != null) {
                staff.setFailedLoginAttempts(0);
                staff.setAccountLockedUntil(null);
                staffRepository.save(staff);
            }
        });
    }
}
