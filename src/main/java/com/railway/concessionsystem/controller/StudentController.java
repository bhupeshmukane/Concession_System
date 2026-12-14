package com.railway.concessionsystem.controller;

import com.railway.concessionsystem.model.Staff;
import com.railway.concessionsystem.model.Student;
import com.railway.concessionsystem.model.Application;
import com.railway.concessionsystem.repository.StaffRepository;
import com.railway.concessionsystem.repository.StudentRepository;
import com.railway.concessionsystem.repository.ApplicationRepository;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import com.railway.concessionsystem.security.ApplicationAccessGuard;
import com.railway.concessionsystem.security.DepartmentResolver;
import com.railway.concessionsystem.service.StudentCsvService;

import com.railway.concessionsystem.service.AuditService;

import java.util.Map;

import java.util.List;
import java.util.LinkedHashMap;
import java.util.stream.Collectors;

/**
 * PHASE 1/2 CHANGE: this entire controller is staff/admin tooling (student
 * roster management) - was previously reachable by anyone since SecurityConfig
 * permitAll()'d everything and only a manual session-attribute check gated it.
 * Now enforced with @PreAuthorize at class level plus JWT authentication.
 * CORS moved to SecurityConfig (Phase 7) - @CrossOrigin removed.
 */
@RestController
@RequestMapping("/api/students")
@PreAuthorize("hasAnyRole('STAFF','ADMIN')")
public class StudentController {

    @Autowired
    private StudentRepository studentRepository;

    @Autowired
    private StaffRepository staffRepository;

    @Autowired
    private AuditService auditService;

    @Autowired
    private ApplicationRepository applicationRepository;

    @Autowired
    private StudentCsvService studentCsvService;

    @Autowired
    private ApplicationAccessGuard accessGuard;

    // ==============================
    // GET ALL STUDENTS
    // ==============================
    @GetMapping
    public List<Map<String, Object>> getAllStudents(Authentication authentication) {

        String staffEmail = authentication.getName();
        Staff staff = staffRepository.findByEmail(staffEmail)
                .orElseThrow(() -> new RuntimeException("Unauthorized"));

        List<String> allowedDepartments = DepartmentResolver.resolveAllowedDepartments(staff.getDepartment());
        return studentRepository.findByDepartmentInUpper(allowedDepartments).stream()
                .map(this::toStudentSummary)
                .collect(Collectors.toList());
    }

    // ==============================
    // GET STUDENT BY ID
    // ==============================
    @PostMapping
    public ResponseEntity<?> createStudent(@RequestBody Student studentRequest, Authentication authentication) {
        String id = studentRequest.getId() != null ? studentRequest.getId().trim() : "";
        String name = studentRequest.getName() != null ? studentRequest.getName().trim() : "";
        String email = studentRequest.getEmail() != null ? studentRequest.getEmail().trim() : "";
        String department = studentRequest.getDepartment() != null ? studentRequest.getDepartment().trim() : "";
        String year = studentRequest.getYear() != null ? studentRequest.getYear().trim() : "";

        if (id.isEmpty() || name.isEmpty() || email.isEmpty() || department.isEmpty() || year.isEmpty()) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "ID, name, email, department, and year are required"));
        }

        boolean isAdmin = authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        if (!isAdmin) {
            Staff staff = staffRepository.findByEmail(authentication.getName())
                    .orElseThrow(() -> new RuntimeException("Unauthorized"));
            if (!DepartmentResolver.isSameCohort(staff.getDepartment(), department)) {
                return ResponseEntity.status(403)
                        .body(Map.of("error", "Cannot create student outside your department"));
            }
        }

        if (studentRepository.existsById(id)) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Student with this ID already exists"));
        }

        if (studentRepository.existsByEmail(email)) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Student with this email already exists"));
        }

        Student student = new Student();
        student.setId(id);
        student.setName(name);
        student.setEmail(email);
        student.setDepartment(department);
        student.setYear(year);
        student.setDob(studentRequest.getDob());
        student.setGender(studentRequest.getGender());
        student.setCategory(studentRequest.getCategory());
        student.setPhone(studentRequest.getPhone());
        student.setHomeStation(studentRequest.getHomeStation());
        student.setCollegeStation(studentRequest.getCollegeStation());
        student.setIsActive(studentRequest.getIsActive() != null ? studentRequest.getIsActive() : true);
        student.setIsDropYear(studentRequest.getIsDropYear() != null ? studentRequest.getIsDropYear() : false);

        Student saved = studentRepository.save(student);

        auditService.log(
                "STUDENT_CREATED",
                "STAFF",
                "STUDENT",
                saved.getId(),
                "Student created in department " + saved.getDepartment()
        );

        return ResponseEntity.ok(toStudentSummary(saved));
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getStudentById(@PathVariable String id, Authentication authentication) {
        accessGuard.assertCanAccessStudentRecords(authentication, id);
        return studentRepository.findById(id)
                .map(student -> {
                    List<Map<String, Object>> applications = applicationRepository.findByStudent_Id(id).stream()
                            .map(this::toApplicationSummary)
                            .collect(Collectors.toList());

                    return ResponseEntity.ok(toStudentWithApplications(student, applications));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    // ==============================
    // UPDATE STUDENT
    // ==============================
    @PutMapping("/{id}")
    public ResponseEntity<?> updateStudent(
            @PathVariable String id,
            @RequestBody Student updatedData,
            Authentication authentication) {

        accessGuard.assertCanAccessStudentRecords(authentication, id);
        Student student = studentRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Student not found"));

        if (updatedData.getName() != null)
            student.setName(updatedData.getName());

        if (updatedData.getEmail() != null)
            student.setEmail(updatedData.getEmail());

        if (updatedData.getCategory() != null)
            student.setCategory(updatedData.getCategory());

        Student saved = studentRepository.save(student);

        return ResponseEntity.ok(toStudentSummary(saved));
    }

    // ==============================
    // TOGGLE ACTIVE STATUS
    // ==============================
    @PutMapping("/{id}/toggle-active")
public ResponseEntity<?> toggleActive(@PathVariable String id, Authentication authentication) {

    accessGuard.assertCanAccessStudentRecords(authentication, id);
    Student student = studentRepository.findById(id)
            .orElseThrow(() -> new RuntimeException("Student not found"));

    boolean newStatus = !student.getIsActive();
    student.setIsActive(newStatus);
    studentRepository.save(student);

    auditService.log(
            "STUDENT_STATUS_TOGGLED",
            "STAFF",
            "STUDENT",
            id,
            "Active status changed to " + newStatus
    );

    return ResponseEntity.ok("Student status updated");
}

    // ==============================
    // TOGGLE DROP YEAR
    // ==============================
    @PutMapping("/{id}/toggle-drop-year")
    public ResponseEntity<?> toggleDropYear(@PathVariable String id, Authentication authentication) {

        accessGuard.assertCanAccessStudentRecords(authentication, id);
        Student student = studentRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Student not found"));

        student.setIsDropYear(!student.getIsDropYear());
        studentRepository.save(student);

        return ResponseEntity.ok("Drop year updated");
    }

    // ==============================
    // DELETE SINGLE STUDENT
    // ==============================
    @DeleteMapping("/{id}")
public ResponseEntity<?> deleteStudent(@PathVariable String id, Authentication authentication) {

    accessGuard.assertCanAccessStudentRecords(authentication, id);
    if (!studentRepository.existsById(id)) {
        return ResponseEntity.notFound().build();
    }

    studentRepository.deleteById(id);

    

    return ResponseEntity.ok("Student deleted");
}
    // ==============================
    // BULK DELETE
    // ==============================
    @DeleteMapping("/bulk-delete")
public ResponseEntity<?> bulkDelete(@RequestBody List<String> ids) {

    studentRepository.deleteAllById(ids);

    

    return ResponseEntity.ok("Students deleted");
}

@PostMapping("/upload")
public ResponseEntity<?> uploadStudents(@RequestParam("file") MultipartFile file) {

    // PHASE 2 PART 4: minimal validation - staff-only endpoint, but still
    // worth rejecting non-CSV / oversized files before they reach the parser.
    if (file.isEmpty()) {
        return ResponseEntity.badRequest().body(Map.of("error", "File is empty"));
    }
    String name = file.getOriginalFilename();
    if (name == null || !name.toLowerCase().endsWith(".csv")) {
        return ResponseEntity.badRequest().body(Map.of("error", "Only .csv files are allowed"));
    }
    if (file.getSize() > 5L * 1024 * 1024) {
        return ResponseEntity.badRequest().body(Map.of("error", "File exceeds 5MB size limit"));
    }

    String result = studentCsvService.uploadStudents(file);

    return ResponseEntity.ok(result);
}

@DeleteMapping("/delete-by-year")
public ResponseEntity<?> deleteStudentsByYear(@RequestBody Map<String, Object> request) {

    String department = (String) request.get("department");
    String year = (String) request.get("year");

    List<Student> students = studentRepository.findByDepartmentAndYear(department, year);
     
    studentRepository.deleteAll(students);
    return ResponseEntity.ok(
        students.size() + " students from " + department + " year " + year 
    );
}

    private Map<String, Object> toStudentSummary(Student student) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", student.getId());
        payload.put("name", student.getName());
        payload.put("dob", student.getDob());
        payload.put("email", student.getEmail());
        payload.put("gender", student.getGender());
        payload.put("department", student.getDepartment());
        payload.put("year", student.getYear());
        payload.put("category", student.getCategory());
        payload.put("isActive", student.getIsActive());
        payload.put("isDropYear", student.getIsDropYear());
        payload.put("homeStation", student.getHomeStation());
        payload.put("collegeStation", student.getCollegeStation());
        payload.put("phone", student.getPhone());
        return payload;
    }

    private Map<String, Object> toStudentWithApplications(Student student,
                                                           List<Map<String, Object>> applications) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", student.getId());
        payload.put("name", student.getName());
        payload.put("dob", student.getDob());
        payload.put("email", student.getEmail());
        payload.put("gender", student.getGender());
        payload.put("department", student.getDepartment());
        payload.put("year", student.getYear());
        payload.put("category", student.getCategory());
        payload.put("isActive", student.getIsActive());
        payload.put("isDropYear", student.getIsDropYear());
        payload.put("homeStation", student.getHomeStation());
        payload.put("collegeStation", student.getCollegeStation());
        payload.put("phone", student.getPhone());
        payload.put("applications", applications);
        return payload;
    }

    private Map<String, Object> toApplicationSummary(Application application) {
        return Map.of(
                "appId", application.getAppId(),
                "status", application.getStatus(),
                "routeFrom", application.getRouteFrom(),
                "routeTo", application.getRouteTo(),
                "applicationDate", application.getApplicationDate(),
                "validUntil", application.getValidUntil(),
                "currentCertificateNo", application.getCurrentCertificateNo()
        );
    }
}