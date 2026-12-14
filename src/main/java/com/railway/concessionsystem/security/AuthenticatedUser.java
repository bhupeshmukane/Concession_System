package com.railway.concessionsystem.security;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;

/**
 * UserDetails implementation shared by both Staff (email/password) and
 * Student (id/DOB/OTP) principals.
 *
 * - For staff: username = email
 * - For student: username = student college ID
 *
 * password is only ever populated for the staff/password-authentication
 * path (CustomUserDetailsService). For JWT-reconstructed principals
 * (JwtAuthenticationFilter) it is always blank, since the filter never
 * performs password checks - the signature check on the token already
 * proved identity.
 */
public class AuthenticatedUser implements UserDetails {

    private final String username;
    private final String password;
    private final String role;
    private final boolean enabled;
    private final boolean accountNonLocked;

    public AuthenticatedUser(String username, String password, String role, boolean enabled) {
        this(username, password, role, enabled, true);
    }

    public AuthenticatedUser(String username, String password, String role, boolean enabled, boolean accountNonLocked) {
        this.username = username;
        this.password = password == null ? "" : password;
        this.role = role;
        this.enabled = enabled;
        this.accountNonLocked = accountNonLocked;
    }

    public String getRole() {
        return role;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority(role));
    }

    @Override
    public String getPassword() {
        return password;
    }

    @Override
    public String getUsername() {
        return username;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return accountNonLocked;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }
}
