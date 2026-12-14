package com.railway.concessionsystem.security;

import com.railway.concessionsystem.model.Staff;

/**
 * PHASE 1 (FINAL HARDENING): single source of truth for turning a Staff
 * row's persisted `role` column into a Spring Security role string.
 *
 * Used in two places that must never disagree:
 *  - CustomUserDetailsService (password login - decides what role a fresh
 *    JWT gets minted with).
 *  - JwtAuthenticationFilter (every subsequent request - re-derives the
 *    role from the CURRENT database row rather than trusting the role
 *    claim baked into the token). This closes the gap where demoting an
 *    admin, or promoting/demoting staff, would otherwise only take effect
 *    once their existing token naturally expired (up to 24h later).
 *
 * Unknown/null/blank values always resolve to the least-privileged
 * ROLE_STAFF - a bad or missing value must never silently grant admin.
 */
public final class StaffRoleResolver {

    private static final String ADMIN_ROLE_VALUE = "ADMIN";

    private StaffRoleResolver() {
    }

    public static String resolve(Staff staff) {
        if (staff == null) {
            return "ROLE_STAFF";
        }
        return ADMIN_ROLE_VALUE.equalsIgnoreCase(staff.getRole()) ? "ROLE_ADMIN" : "ROLE_STAFF";
    }
}
