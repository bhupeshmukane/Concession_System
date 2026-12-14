package com.railway.concessionsystem.security;

import com.railway.concessionsystem.model.Staff;
import com.railway.concessionsystem.repository.StaffRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/**
 * Only used for the STAFF email/password credential check that backs
 * AuthenticationManager / DaoAuthenticationProvider in SecurityConfig.
 *
 * Students never authenticate with a password (ID + DOB + OTP flow), so
 * they are intentionally not resolvable through this service - their
 * tokens are issued directly by AuthController after OTP verification.
 *
 * PHASE 1 (FINAL HARDENING): ROLE_ADMIN is now a real, persisted
 * distinction (Staff.role), not just wiring with nothing behind it. Only
 * a row with role == "ADMIN" (case-insensitive) gets ROLE_ADMIN; every
 * other value - including null, blank, or anything unrecognized - is
 * treated as ROLE_STAFF. That "unknown => least privilege" default is
 * deliberate: a bad/missing value must never silently grant admin.
 */
@Service
public class CustomUserDetailsService implements UserDetailsService {

    private final StaffRepository staffRepository;

    public CustomUserDetailsService(StaffRepository staffRepository) {
        this.staffRepository = staffRepository;
    }

    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        Staff staff = staffRepository.findByEmail(email)
                .orElseThrow(() -> new UsernameNotFoundException("No staff account for: " + email));

        boolean locked = staff.getAccountLockedUntil() != null
                && staff.getAccountLockedUntil().isAfter(java.time.LocalDateTime.now());

        String role = StaffRoleResolver.resolve(staff);

        return new AuthenticatedUser(
                staff.getEmail(),
                staff.getPassword(),
                role,
                true,
                !locked
        );
    }
}
