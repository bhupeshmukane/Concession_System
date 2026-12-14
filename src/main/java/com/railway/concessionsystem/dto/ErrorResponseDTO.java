package com.railway.concessionsystem.dto;

import java.time.Instant;
import java.util.List;

public class ErrorResponseDTO {

    private final boolean success = false;
    private final String timestamp;
    private final int status;
    private final String error;
    private final String message;
    private final List<String> details; // e.g. field validation errors, null if none

    public ErrorResponseDTO(int status, String error, String message, List<String> details) {
        this.timestamp = Instant.now().toString();
        this.status = status;
        this.error = error;
        this.message = message;
        this.details = details;
    }

    public ErrorResponseDTO(int status, String error, String message) {
        this(status, error, message, null);
    }

    public boolean isSuccess() { return success; }
    public String getTimestamp() { return timestamp; }
    public int getStatus() { return status; }
    public String getError() { return error; }
    public String getMessage() { return message; }
    public List<String> getDetails() { return details; }
}
