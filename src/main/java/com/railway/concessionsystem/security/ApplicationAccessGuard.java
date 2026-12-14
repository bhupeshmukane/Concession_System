package com.railway.concessionsystem.security;

import com.railway.concessionsystem.model.Application;
import com.railway.concessionsystem.model.Staff;
import com.railway.concessionsystem.model.Student;
import com.railway.concessionsystem.repository.StaffRepository;
import com.railway.concessionsystem.repository.StudentRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * PHASE 2 PART 1 (IDOR - CRITICAL) - single place that decides "can this
 * caller see this record", used by every endpoint in ApplicationController
 * (and anywhere else student/application ownership matters) instead of each
 * controller method reimplementing its own ad-hoc check.
 *
 * Rules:
 *  - ROLE_ADMIN: unrestricted.
 *  - ROLE_STAFF: only records belonging to their own department.
 *  - ROLE_STUDENT: only their own records.
 *
 * Every method throws AccessDeniedException (-> 403 via JwtAccessDeniedHandler
 * / GlobalExceptionHandler) rather than returning a boolean, so a controller
 * can never accidentally forget to check the return value.
 */
@Component
public class ApplicationAccessGuard {

    private static final String ROLE_ADMIN = "ROLE_ADMIN";
    private static final String ROLE_STAFF = "ROLE_STAFF";
    private static final String ROLE_STUDENT = "ROLE_STUDENT";

    private final StaffRepository staffRepository;
    private final StudentRepository studentRepository;

    public ApplicationAccessGuard(StaffRepository staffRepository, StudentRepository studentRepository) {
        this.staffRepository = staffRepository;
        this.studentRepository = studentRepository;
    }

    /** Ownership check for a specific Application record. */
    public void assertCanAccessApplication(Authentication authentication, Application application) {
        String role = primaryRole(authentication);

        if (ROLE_ADMIN.equals(role)) {
            return;
        }

        if (ROLE_STUDENT.equals(role)) {
            String ownerId = application.getStudentId();
            if (ownerId == null || !ownerId.equals(authentication.getName())) {
                throw new AccessDeniedException("You are not permitted to access this application.");
            }
            return;
        }

        if (ROLE_STAFF.equals(role)) {
            Staff staff = requireStaff(authentication);
            Student owner = application.getStudent();
            if (owner == null || !sameDepartment(staff.getDepartment(), owner.getDepartment())) {
                throw new AccessDeniedException("This application is outside your department.");
            }
            return;
        }

        throw new AccessDeniedException("Access denied.");
    }

    /**
     * Ownership check for endpoints keyed by a raw studentId path variable
     * (certificate-history, previous-passes, last-certificate, applications
     * by student, etc.) rather than a loaded Application entity.
     */
    public void assertCanAccessStudentRecords(Authentication authentication, String studentId) {
        String role = primaryRole(authentication);

        if (ROLE_ADMIN.equals(role)) {
            return;
        }

        if (ROLE_STUDENT.equals(role)) {
            if (studentId == null || !studentId.equals(authentication.getName())) {
                throw new AccessDeniedException("You are not permitted to access this student's records.");
            }
            return;
        }

        if (ROLE_STAFF.equals(role)) {
            Staff staff = requireStaff(authentication);
            Optional<Student> student = studentRepository.findById(studentId);
            // If the student doesn't exist there is nothing to leak; let the
            // controller's normal "not found"/empty-list handling take over
            // rather than turning a bad ID into an access-denied signal.
            if (student.isPresent() && !sameDepartment(staff.getDepartment(), student.get().getDepartment())) {
                throw new AccessDeniedException("This student is outside your department.");
            }
            return;
        }

        throw new AccessDeniedException("Access denied.");
    }

    private Staff requireStaff(Authentication authentication) {
        return staffRepository.findByEmail(authentication.getName())
                .orElseThrow(() -> new AccessDeniedException("Staff account not found."));
    }

    private boolean sameDepartment(String a, String b) {
        return DepartmentResolver.isSameCohort(a, b);
    }

    private String primaryRole(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .findFirst()
                .map(Object::toString)
                .orElse("");
    }
}
