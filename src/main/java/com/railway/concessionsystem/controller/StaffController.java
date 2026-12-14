package com.railway.concessionsystem.controller;

import com.railway.concessionsystem.model.Staff;
import com.railway.concessionsystem.repository.StaffRepository;
import com.railway.concessionsystem.service.AuditService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.Map;
import java.util.Optional;

/**
 * PHASE 1/2/6 CHANGE: under the OLD SecurityConfig (permitAll() on every
 * request), the `principal == null` checks below NEVER actually blocked
 * anyone, because Spring Security never populated a Principal in the first
 * place for permitAll() requests - full staff CRUD (including creating and
 * deleting staff accounts) was reachable with zero authentication. Now
 * enforced with @PreAuthorize + JWT. CORS moved to SecurityConfig (Phase 7).
 *
 * The Staff entity's password field carries @JsonProperty(WRITE_ONLY) (see
 * model/Staff.java) so none of the endpoints below leak the BCrypt hash in
 * their JSON responses.
 *
 * PHASE 1 (FINAL HARDENING) - real ADMIN role:
 * Previously every staff row was treated identically (ROLE_STAFF), so the
 * class-level @PreAuthorize("hasAnyRole('STAFF','ADMIN')") meant ANY staff
 * member could create, edit, or delete ANY other staff account, including
 * resetting someone else's password. Staff.role is now a real persisted
 * column (see CustomUserDetailsService / StaffRoleResolver), and the
 * mutating endpoints below are overridden with a method-level
 * @PreAuthorize("hasRole('ADMIN')") - Spring Security method security uses
 * the MOST SPECIFIC @PreAuthorize for a given join point (method overrides
 * class), so these four endpoints now require ADMIN while the read
 * endpoints remain open to any authenticated staff member, unchanged from
 * before.
 *
 * All four ADMIN-only mutations are now also written to the audit log
 * (AuditService) - this previously had zero audit trail at all.
 */
@RestController
@RequestMapping("/api/staff")
@PreAuthorize("hasAnyRole('STAFF','ADMIN')")
public class StaffController {

    @Autowired
    private StaffRepository staffRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private AuditService auditService;

    // ==========================
    // Get all staff members (any authenticated staff/admin - unchanged)
    // ==========================
    @GetMapping
    public ResponseEntity<?> getAllStaff(Principal principal) {

        if (principal == null) {
            return ResponseEntity.status(401)
                    .body(Map.of("error", "Unauthorized"));
        }

        return ResponseEntity.ok(staffRepository.findAll());
    }

    // ==========================
    // Get staff by ID (any authenticated staff/admin - unchanged)
    // ==========================
    @GetMapping("/{id}")
    public ResponseEntity<?> getStaffById(
            @PathVariable Integer id,
            Principal principal
    ) {

        if (principal == null) {
            return ResponseEntity.status(401)
                    .body(Map.of("error", "Unauthorized"));
        }

        Optional<Staff> staff = staffRepository.findById(id);
        return staff.map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    // ==========================
    // Create new staff - ADMIN ONLY
    // ==========================
    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> createStaff(
            @RequestBody Staff staff,
            Principal principal
    ) {

        if (principal == null) {
            return ResponseEntity.status(401)
                    .body(Map.of("error", "Unauthorized"));
        }

        try {
            if (staffRepository.existsByEmail(staff.getEmail())) {
                return ResponseEntity.badRequest()
                        .body(Map.of("error", "Email already registered"));
            }

            if (staff.getDepartment() == null || staff.getDepartment().isBlank()) {
                return ResponseEntity.badRequest()
                        .body(Map.of("error", "Department is required"));
            }

            // Defensive default: even though only ADMIN can reach this endpoint,
            // an unrecognized/blank role value must still resolve to the
            // least-privileged STAFF rather than whatever was echoed back by
            // the entity's Java field default.
            if (staff.getRole() == null || staff.getRole().isBlank()) {
                staff.setRole("STAFF");
            }

            staff.setPassword(passwordEncoder.encode(staff.getPassword()));
            Staff savedStaff = staffRepository.save(staff);

            auditService.log("STAFF_CREATED", principal.getName(), "STAFF",
                    String.valueOf(savedStaff.getId()),
                    "Created staff account " + savedStaff.getEmail() + " (role=" + savedStaff.getRole() + ")");

            return ResponseEntity.ok(savedStaff);

        } catch (Exception e) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Failed to create staff: " + e.getMessage()));
        }
    }

    // ==========================
    // Update staff - ADMIN ONLY
    // ==========================
    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> updateStaff(
            @PathVariable Integer id,
            @RequestBody Staff staffDetails,
            Principal principal
    ) {

        if (principal == null) {
            return ResponseEntity.status(401)
                    .body(Map.of("error", "Unauthorized"));
        }

        Optional<Staff> staffOptional = staffRepository.findById(id);

        if (staffOptional.isPresent()) {
            Staff staff = staffOptional.get();

            if (staffDetails.getName() != null) {
                staff.setName(staffDetails.getName());
            }

            if (staffDetails.getEmail() != null &&
                    !staffDetails.getEmail().equals(staff.getEmail())) {

                if (staffRepository.existsByEmail(staffDetails.getEmail())) {
                    return ResponseEntity.badRequest()
                            .body(Map.of("error", "Email already in use"));
                }
                staff.setEmail(staffDetails.getEmail());
            }

            if (staffDetails.getPassword() != null &&
                    !staffDetails.getPassword().isEmpty()) {
                staff.setPassword(passwordEncoder.encode(staffDetails.getPassword()));
            }

            if (staffDetails.getDepartment() != null) {
                staff.setDepartment(staffDetails.getDepartment());
            }

            if (staffDetails.getRole() != null && !staffDetails.getRole().isBlank()) {
                staff.setRole(staffDetails.getRole());
            }

            Staff updatedStaff = staffRepository.save(staff);

            auditService.log("STAFF_UPDATED", principal.getName(), "STAFF",
                    String.valueOf(updatedStaff.getId()),
                    "Updated staff account " + updatedStaff.getEmail());

            return ResponseEntity.ok(updatedStaff);
        }

        return ResponseEntity.notFound().build();
    }

    // ==========================
    // Reset a staff member's password - ADMIN ONLY
    //
    // PHASE 1 (FINAL HARDENING): dedicated endpoint for the "reset staff
    // passwords" requirement, kept separate from the general updateStaff
    // above (which can still also change a password inline - unchanged,
    // for backward API compatibility) so a password reset is its own,
    // clearly-audited action rather than folded into a generic update.
    // ==========================
    @PutMapping("/{id}/reset-password")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> resetStaffPassword(
            @PathVariable Integer id,
            @RequestBody Map<String, String> body,
            Principal principal
    ) {

        if (principal == null) {
            return ResponseEntity.status(401)
                    .body(Map.of("error", "Unauthorized"));
        }

        String newPassword = body.get("newPassword");
        if (newPassword == null || newPassword.isBlank()) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "newPassword is required"));
        }

        Optional<Staff> staffOptional = staffRepository.findById(id);
        if (staffOptional.isEmpty()) {
            return ResponseEntity.notFound().build();
        }

        Staff staff = staffOptional.get();
        staff.setPassword(passwordEncoder.encode(newPassword));
        staffRepository.save(staff);

        auditService.log("STAFF_PASSWORD_RESET", principal.getName(), "STAFF",
                String.valueOf(staff.getId()),
                "Password reset for " + staff.getEmail());

        return ResponseEntity.ok(Map.of("message", "Password reset successfully"));
    }

    // ==========================
    // Delete staff - ADMIN ONLY
    // ==========================
    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> deleteStaff(
            @PathVariable Integer id,
            Principal principal
    ) {

        if (principal == null) {
            return ResponseEntity.status(401)
                    .body(Map.of("error", "Unauthorized"));
        }

        Optional<Staff> staffOptional = staffRepository.findById(id);
        if (staffOptional.isPresent()) {
            String email = staffOptional.get().getEmail();
            staffRepository.deleteById(id);

            auditService.log("STAFF_DELETED", principal.getName(), "STAFF",
                    String.valueOf(id), "Deleted staff account " + email);

            return ResponseEntity.ok(
                    Map.of("message", "Staff deleted successfully")
            );
        }

        return ResponseEntity.notFound().build();
    }

    // ==========================
    // Get staff by email (any authenticated staff/admin - unchanged)
    // ==========================
    @GetMapping("/email/{email}")
    public ResponseEntity<?> getStaffByEmail(
            @PathVariable String email,
            Principal principal
    ) {

        if (principal == null) {
            return ResponseEntity.status(401)
                    .body(Map.of("error", "Unauthorized"));
        }

        Optional<Staff> staff = staffRepository.findByEmail(email);
        return staff.map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }
}
