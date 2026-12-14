package com.railway.concessionsystem.controller;

import com.railway.concessionsystem.model.Application;
import com.railway.concessionsystem.model.ApplicationStatus;
import com.railway.concessionsystem.model.CertificateHistory;
import com.railway.concessionsystem.model.Staff;
import com.railway.concessionsystem.security.ApplicationAccessGuard;
import com.railway.concessionsystem.security.DepartmentResolver;
import com.railway.concessionsystem.service.ApplicationService;
import com.railway.concessionsystem.repository.ApplicationRepository;
import com.railway.concessionsystem.repository.StaffRepository;
import com.railway.concessionsystem.repository.CertificateHistoryRepository;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.StringWriter;
import java.util.List;
import java.util.Map;

/**
 * PHASE 1/2 CHANGE: mixed student/staff controller - session-attribute checks
 * replaced with per-endpoint @PreAuthorize (student-self endpoints stay open
 * to ROLE_STUDENT, staff-only endpoints restricted to ROLE_STAFF/ROLE_ADMIN).
 * CORS moved to SecurityConfig (Phase 7) - @CrossOrigin removed.
 *
 * PHASE 2 PART 1 (IDOR) FIX: every endpoint that takes an application id or
 * studentId now calls ApplicationAccessGuard before returning data, so a
 * student can no longer view another student's application by
 * guessing/incrementing the id, and staff are confined to their own
 * department.
 */
@RestController
@RequestMapping("/api/applications")
public class ApplicationController {

    @Autowired
    private ApplicationService applicationService;

    @Autowired
    private ApplicationRepository applicationRepository;

    @Autowired
    private StaffRepository staffRepository;

    @Autowired
    private CertificateHistoryRepository certificateHistoryRepository;

    @Autowired
    private ApplicationAccessGuard accessGuard;

    // ==========================
    // CREATE APPLICATION
    // ==========================
    @PostMapping(consumes = "multipart/form-data")
    @PreAuthorize("hasAnyRole('STUDENT','STAFF','ADMIN')")
    public ResponseEntity<?> createApplication(
            @RequestParam String studentId,
            @RequestParam String studentName,
            @RequestParam String studentDob,
            @RequestParam String address,
            @RequestParam String routeFrom,
            @RequestParam String routeTo,
            @RequestParam String category,
            @RequestParam String concessionType,
            @RequestParam String concessionClass,
            @RequestParam String previousCertificateNo,
            @RequestParam String previousTicketNo,
            @RequestParam(required = false) MultipartFile casteCertificate,
            @RequestParam MultipartFile aadharCard,
            @RequestParam(required = false) MultipartFile otherDocument,
            @RequestParam MultipartFile previousPass,
            Authentication authentication
    ) {
        try {
            // IDOR guard: a student may only submit an application under their
            // own studentId. Staff/admin may submit on a student's behalf.
            boolean isStudent = authentication.getAuthorities().stream()
                    .anyMatch(a -> a.getAuthority().equals("ROLE_STUDENT"));
            if (isStudent && !authentication.getName().equals(studentId)) {
                return ResponseEntity.status(403)
                        .body(Map.of("error", "You may only submit an application for your own student ID"));
            }

            // Validate cooldown eligibility first
            applicationService.validateEligibility(studentId);

            Application saved = applicationService.createApplication(
                    studentId,
                    studentName,
                    studentDob,
                    address,
                    routeFrom,
                    routeTo,
                    category,
                    concessionType,
                    concessionClass,
                    previousCertificateNo,
                    previousTicketNo,
                    casteCertificate,
                    aadharCard,
                    otherDocument,
                    previousPass
            );

            return ResponseEntity.ok(saved);

        } catch (Exception e) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", e.getMessage()));
        }
    }

    // ==========================
    // GET APPLICATION BY ID
    // ==========================
    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('STUDENT','STAFF','ADMIN')")
    public ResponseEntity<Application> getApplicationById(@PathVariable Long id, Authentication authentication) {
        return applicationRepository.findById(id)
                .map(application -> {
                    accessGuard.assertCanAccessApplication(authentication, application);
                    return ResponseEntity.ok(application);
                })
                .orElse(ResponseEntity.notFound().build());
    }

    // ==============================
    // Staff: View caste certificate
    // ==============================
    @GetMapping("/{id}/caste-certificate")
    @PreAuthorize("hasAnyRole('STAFF','ADMIN')")
    public ResponseEntity<?> getCasteCertificate(@PathVariable Long id, Authentication authentication) {
        return applicationRepository.findById(id)
                .map(application -> {
                    accessGuard.assertCanAccessApplication(authentication, application);

                    // Check category
                    String category = application.getCategory();
                    if (category == null ||
                            !(category.equalsIgnoreCase("SC") || category.equalsIgnoreCase("ST"))) {
                        return ResponseEntity.badRequest()
                                .body(Map.of("error", "Caste certificate not applicable for this category"));
                    }

                    // Check certificate path
                    String certificatePath = application.getCasteCertificate();
                    if (certificatePath == null || certificatePath.isBlank()) {
                        return ResponseEntity.badRequest()
                                .body(Map.of("error", "Caste certificate not uploaded"));
                    }

                    // Return file URL
                    return ResponseEntity.ok(
                            Map.of("certificateUrl", certificatePath)
                    );
                })
                .orElse(ResponseEntity.notFound().build());
    }

    // ==============================
    // Staff: View Aadhaar card
    // ==============================
    @GetMapping("/{id}/aadhar-card")
    @PreAuthorize("hasAnyRole('STAFF','ADMIN')")
    public ResponseEntity<?> getAadharCard(@PathVariable Long id, Authentication authentication) {
        return applicationRepository.findById(id)
                .map(application -> {
                    accessGuard.assertCanAccessApplication(authentication, application);

                    // Check Aadhaar path
                    String aadharPath = application.getAadharCard();
                    if (aadharPath == null || aadharPath.isBlank()) {
                        return ResponseEntity.badRequest()
                                .body(Map.of("error", "Aadhaar card not uploaded"));
                    }

                    // Return file URL
                    return ResponseEntity.ok(
                            Map.of("aadharUrl", aadharPath)
                    );
                })
                .orElse(ResponseEntity.notFound().build());
    }

    // ==========================
    // UPDATE STATUS (STAFF)
    // ==========================
    @PutMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('STAFF','ADMIN')")
    public ResponseEntity<?> updateApplicationStatus(
            @PathVariable Long id,
            @RequestBody Map<String, String> request,
            Authentication authentication
    ) {
        try {
            Application existing = applicationRepository.findById(id)
                    .orElseThrow(() -> new RuntimeException("Application not found"));
            accessGuard.assertCanAccessApplication(authentication, existing);

            String statusStr = request.get("status");
            String rejectionReason = request.get("rejectionReason");

            if (statusStr == null) {
                return ResponseEntity.badRequest()
                        .body(Map.of("error", "Status is required"));
            }

            ApplicationStatus status =
                    ApplicationStatus.valueOf(statusStr.toUpperCase());

            Application updated =
                    applicationService.updateApplicationStatus(id, status, rejectionReason);

            return ResponseEntity.ok(updated);

        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Invalid status value"));
        } catch (org.springframework.security.access.AccessDeniedException e) {
            throw e; // let GlobalExceptionHandler produce a proper 403
        } catch (Exception e) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", e.getMessage()));
        }
    }

    // ==========================
    // ASSIGN CERTIFICATE
    // ==========================
    @PutMapping("/{id}/certificate")
    @PreAuthorize("hasAnyRole('STAFF','ADMIN')")
    public ResponseEntity<?> assignCertificateNumber(
            @PathVariable Long id,
            @RequestBody Map<String, String> request,
            Authentication authentication
    ) {
        try {
            Application existing = applicationRepository.findById(id)
                    .orElseThrow(() -> new RuntimeException("Application not found"));
            accessGuard.assertCanAccessApplication(authentication, existing);

            String certificateNo = request.get("certificateNo");

            if (certificateNo == null || certificateNo.isBlank()) {
                return ResponseEntity.badRequest()
                        .body(Map.of("error", "Certificate number is required"));
            }

            Application updated =
                    applicationService.assignCertificateNumber(id, certificateNo);

            return ResponseEntity.ok(updated);

        } catch (org.springframework.security.access.AccessDeniedException e) {
            throw e; // let GlobalExceptionHandler produce a proper 403
        } catch (Exception e) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", e.getMessage()));
        }
    }

    // ==========================
    // GET BY STUDENT
    // ==========================
    @GetMapping("/student/{studentId}")
    @PreAuthorize("hasAnyRole('STUDENT','STAFF','ADMIN')")
    public List<Application> getApplicationsByStudent(@PathVariable String studentId, Authentication authentication) {
        accessGuard.assertCanAccessStudentRecords(authentication, studentId);
        return applicationRepository.findByStudent_Id(studentId);
    }

    // ==========================
    // STATS
    // ==========================
    @GetMapping("/stats")
    @PreAuthorize("hasAnyRole('STAFF','ADMIN')")
    public ResponseEntity<?> getStats(Authentication authentication) {

        Staff staff = staffRepository.findByEmail(authentication.getName())
                .orElseThrow(() -> new RuntimeException("Staff not found"));

        List<Application> applications =
                applicationService.getApplicationsForMultipleDepartments(
                        DepartmentResolver.resolveAllowedDepartments(staff.getDepartment()));

        long pending = applications.stream()
                .filter(app -> app.getStatus() == ApplicationStatus.PENDING)
                .count();
        long approved = applications.stream()
                .filter(app -> app.getStatus() == ApplicationStatus.APPROVED)
                .count();
        long issued = applications.stream()
                .filter(app -> app.getStatus() == ApplicationStatus.ISSUED)
                .count();
        long rejected = applications.stream()
                .filter(app -> app.getStatus() == ApplicationStatus.REJECTED)
                .count();

        return ResponseEntity.ok(
                Map.of(
                        "total", (long) applications.size(),
                        "pending", pending,
                        "approved", approved,
                        "issued", issued,
                        "rejected", rejected
                )
        );
    }

    // ==========================
    // STAFF DEPARTMENT FILTER
    // ==========================
    @GetMapping("/staff")
    @PreAuthorize("hasAnyRole('STAFF','ADMIN')")
    public ResponseEntity<?> getApplicationsForStaff(Authentication authentication) {

        try {
            Staff staff = staffRepository.findByEmail(authentication.getName())
                    .orElseThrow(() -> new RuntimeException("Staff not found"));

            List<String> allowedDepartments = DepartmentResolver.resolveAllowedDepartments(staff.getDepartment());

            List<Application> applications =
                    applicationService.getApplicationsForMultipleDepartments(allowedDepartments);

            return ResponseEntity.ok(applications);

        } catch (Exception e) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", e.getMessage()));
        }
    }

    // ==========================
// GET APPLICATION VALIDITY INFO
// ==========================
@GetMapping("/{id}/validity")
@PreAuthorize("hasAnyRole('STUDENT','STAFF','ADMIN')")
public ResponseEntity<?> getApplicationValidity(@PathVariable Long id, Authentication authentication) {

    try {
        Application existing = applicationRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Application not found"));
        accessGuard.assertCanAccessApplication(authentication, existing);

        return ResponseEntity.ok(
                applicationService.getApplicationWithValidity(id)
        );
    } catch (org.springframework.security.access.AccessDeniedException e) {
        throw e; // let GlobalExceptionHandler produce a proper 403
    } catch (Exception e) {
        return ResponseEntity.badRequest()
                .body(Map.of("error", e.getMessage()));
    }
}

    // ==========================
    // STAFF OVERRIDE
    // ==========================
    @PutMapping("/staff/override/{studentId}")
    @PreAuthorize("hasAnyRole('STAFF','ADMIN')")
    public ResponseEntity<?> enableOverride(@PathVariable String studentId, Authentication authentication) {

        accessGuard.assertCanAccessStudentRecords(authentication, studentId);
        applicationService.enableOverrideForStudent(studentId);

        return ResponseEntity.ok(
                Map.of("message", "Override enabled successfully")
        );
    }

    // ==========================
    // CSV REPORT
    // ==========================
    @GetMapping("/staff/reports/applications/csv")
    @PreAuthorize("hasAnyRole('STAFF','ADMIN')")
    public ResponseEntity<String> generateCSV(Authentication authentication) {

        Staff staff = staffRepository.findByEmail(authentication.getName())
                .orElseThrow(() -> new RuntimeException("Staff not found"));

        List<String> allowedDepartments = DepartmentResolver.resolveAllowedDepartments(staff.getDepartment());

        List<Application> applications =
                applicationService.getApplicationsForMultipleDepartments(allowedDepartments);

        StringWriter csv = new StringWriter();

        csv.append("Application ID,Student ID,Route,Status,Valid Until\n");

        for (Application app : applications) {

            csv.append(app.getAppId().toString()).append(",");
            csv.append(app.getStudent().getId()).append(",");
            csv.append(app.getRouteFrom()).append(" - ")
                    .append(app.getRouteTo()).append(",");
            csv.append(app.getStatus().toString()).append(",");
            csv.append(app.getValidUntil() != null ?
                    app.getValidUntil().toString() : "").append("\n");
        }

        return ResponseEntity.ok()
                .header("Content-Type", "text/csv")
                .header("Content-Disposition",
                        "attachment; filename=applications.csv")
                .body(csv.toString());
    }

    @GetMapping("/student/{studentID}/certificate-history")
    @PreAuthorize("hasAnyRole('STUDENT','STAFF','ADMIN')")
    public List<CertificateHistory> getCertificateHistory(
        @PathVariable String studentID, Authentication authentication) {
        accessGuard.assertCanAccessStudentRecords(authentication, studentID);
        return certificateHistoryRepository
        .findByApplication_Student_IdOrderByIssueDateDesc(studentID);
    }

    @GetMapping("/student/{studentID}/previous-passes")
    @PreAuthorize("hasAnyRole('STUDENT','STAFF','ADMIN')")
    public List<Application> getPreviousPasses(
        @PathVariable String studentID, Authentication authentication) {
        accessGuard.assertCanAccessStudentRecords(authentication, studentID);
        return applicationRepository.findByStudent_IdAndStatusInOrderByIssueDateDesc(
                studentID,
                List.of(ApplicationStatus.ISSUED, ApplicationStatus.EXPIRED)
        );
    }   
 
    // ==========================
// GET LAST CERTIFICATE NUMBER
// ==========================
@GetMapping("/student/{studentId}/last-certificate")
@PreAuthorize("hasAnyRole('STUDENT','STAFF','ADMIN')")
public ResponseEntity<?> getLastCertificate(@PathVariable String studentId, Authentication authentication) {

    accessGuard.assertCanAccessStudentRecords(authentication, studentId);
    Application app = applicationService.getLastIssuedApplication(studentId);

    if (app == null) {
        return ResponseEntity.ok(Map.of("exists", false));
    }

    return ResponseEntity.ok(Map.of(
            "exists", true,
            "certificateNo", app.getCurrentCertificateNo(),
            "issueDate", app.getIssueDate(),
            "validUntil", app.getValidUntil(),
            "status", app.getStatus()
    ));
}
}