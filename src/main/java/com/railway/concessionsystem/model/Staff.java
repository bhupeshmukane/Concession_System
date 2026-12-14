package com.railway.concessionsystem.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Entity
@Table(name = "staff")
@Data
public class Staff {
    
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id; // Change from Long to Integer
    
    @NotNull
    private String name;
    
    @Email
    @NotNull
    @Column(unique = true)
    private String email;
    
    @NotNull
    // SECURITY FIX: WRITE_ONLY means incoming request bodies (createStaff,
    // updateStaff) can still set a plaintext password, but it is never
    // included when this entity is serialized back out in a response -
    // every staff endpoint (getAllStaff, getStaffById, createStaff, etc.)
    // was previously leaking the BCrypt hash in its JSON response.
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String password;

    @Column(nullable = false)
    private String department;

    // PHASE 2 PART 3: login brute-force protection. Nullable/defaulted so
    // Hibernate's ddl-auto=update can add these columns to existing rows
    // without a migration script.
    @Column(name = "failed_login_attempts")
    private Integer failedLoginAttempts = 0;

    @Column(name = "account_locked_until")
    private java.time.LocalDateTime accountLockedUntil;

    // PHASE 1 (FINAL HARDENING): real ADMIN vs STAFF distinction. Every
    // existing row defaults to "STAFF" (nullable=false + Java default so
    // ddl-auto=update can add this column to existing tables without a
    // migration script - same pattern already used for failedLoginAttempts
    // above). CustomUserDetailsService reads this to decide ROLE_STAFF vs
    // ROLE_ADMIN; it is intentionally NOT trusted from anywhere else.
    // There is no API path that lets a STAFF account promote itself or
    // anyone else - see StaffController (create/update/delete/reset-password
    // are all @PreAuthorize("hasRole('ADMIN')") now). Promoting the very
    // first admin is a direct DB operation - see ENVIRONMENT.md.
    @Column(nullable = false, length = 20)
    private String role = "STAFF";

    public String getDepartment() {
    return department;
    }

    public void setDepartment(String department) {
        this.department = department;
    }

}