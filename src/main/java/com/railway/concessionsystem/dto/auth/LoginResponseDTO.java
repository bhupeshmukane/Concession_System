package com.railway.concessionsystem.dto.auth;

public class LoginResponseDTO {

    private final String accessToken;
    private final long expiresIn; // seconds
    private final String role;   // "student" | "staff"
    private final StudentSummaryDTO student; // null for staff logins
    private final StaffSummaryDTO staff;     // null for student logins

    private LoginResponseDTO(String accessToken, long expiresIn, String role,
                              StudentSummaryDTO student, StaffSummaryDTO staff) {
        this.accessToken = accessToken;
        this.expiresIn = expiresIn;
        this.role = role;
        this.student = student;
        this.staff = staff;
    }

    public static LoginResponseDTO forStudent(String accessToken, long expiresInSeconds, StudentSummaryDTO student) {
        return new LoginResponseDTO(accessToken, expiresInSeconds, "student", student, null);
    }

    public static LoginResponseDTO forStaff(String accessToken, long expiresInSeconds, StaffSummaryDTO staff) {
        return new LoginResponseDTO(accessToken, expiresInSeconds, "staff", null, staff);
    }

    public String getAccessToken() { return accessToken; }
    public long getExpiresIn() { return expiresIn; }
    public String getRole() { return role; }
    public StudentSummaryDTO getStudent() { return student; }
    public StaffSummaryDTO getStaff() { return staff; }
}
