package com.railway.concessionsystem.dto.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public class StudentOtpRequestDTO {

    @NotBlank(message = "studentId is required")
    @Pattern(regexp = "^[A-Za-z0-9]{4,20}$", message = "studentId format is invalid")
    private String studentId;

    @NotBlank(message = "dob is required")
    @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$", message = "dob must be in yyyy-MM-dd format")
    private String dob;

    public String getStudentId() {
        return studentId;
    }

    public void setStudentId(String studentId) {
        this.studentId = studentId;
    }

    public String getDob() {
        return dob;
    }

    public void setDob(String dob) {
        this.dob = dob;
    }
}
