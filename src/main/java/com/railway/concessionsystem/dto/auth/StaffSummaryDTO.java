package com.railway.concessionsystem.dto.auth;

import com.railway.concessionsystem.model.Staff;

/**
 * SECURITY FIX: the previous implementation returned the raw Staff JPA
 * entity (staff.get()) in the login response, which included the BCrypt
 * password hash in the JSON body. This DTO excludes it.
 */
public class StaffSummaryDTO {

    private final Integer id;
    private final String name;
    private final String email;
    private final String department;

    public StaffSummaryDTO(Staff staff) {
        this.id = staff.getId();
        this.name = staff.getName();
        this.email = staff.getEmail();
        this.department = staff.getDepartment();
    }

    public Integer getId() { return id; }
    public String getName() { return name; }
    public String getEmail() { return email; }
    public String getDepartment() { return department; }
}
