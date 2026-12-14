package com.railway.concessionsystem.dto.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public class StudentVerifyOtpDTO {

    @NotBlank(message = "studentId is required")
    @Pattern(regexp = "^[A-Za-z0-9]{4,20}$", message = "studentId format is invalid")
    private String studentId;

    @NotBlank(message = "otp is required")
    @Pattern(regexp = "^\\d{4,8}$", message = "otp must be numeric")
    private String otp;

    public String getStudentId() {
        return studentId;
    }

    public void setStudentId(String studentId) {
        this.studentId = studentId;
    }

    public String getOtp() {
        return otp;
    }

    public void setOtp(String otp) {
        this.otp = otp;
    }
}
