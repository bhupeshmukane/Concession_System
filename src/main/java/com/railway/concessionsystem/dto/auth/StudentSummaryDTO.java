package com.railway.concessionsystem.dto.auth;

import com.railway.concessionsystem.model.Student;

import java.time.LocalDate;

/**
 * Field set intentionally matches what the old session-based /api/auth
 * responses returned, to avoid a breaking change for the frontend.
 */
public class StudentSummaryDTO {

    private final String id;
    private final String name;
    private final String email;
    private final LocalDate dob;
    private final String department;
    private final String year;
    private final String category;
    private final Boolean isActive;

    public StudentSummaryDTO(Student student) {
        this.id = student.getId();
        this.name = student.getName();
        this.email = student.getEmail();
        this.dob = student.getDob();
        this.department = student.getDepartment();
        this.year = student.getYear();
        this.category = student.getCategory();
        this.isActive = student.getIsActive();
    }

    public String getId() { return id; }
    public String getName() { return name; }
    public String getEmail() { return email; }
    public LocalDate getDob() { return dob; }
    public String getDepartment() { return department; }
    public String getYear() { return year; }
    public String getCategory() { return category; }
    public Boolean getIsActive() { return isActive; }
}
