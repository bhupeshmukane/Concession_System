package com.railway.concessionsystem.controller;

import com.railway.concessionsystem.model.AuditLog;
import com.railway.concessionsystem.repository.AuditRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * PHASE 1/2/6 CHANGE: audit logs (login/logout/OTP/application-status
 * history) were previously reachable by ANY caller since SecurityConfig
 * permitAll()'d everything - no session check existed here at all. Now
 * restricted to STAFF/ADMIN. CORS moved to SecurityConfig (Phase 7).
 */
@RestController
@RequestMapping("/api/audit")
@PreAuthorize("hasAnyRole('STAFF','ADMIN')")
public class AuditController {

    @Autowired
    private AuditRepository auditRepository;

    @GetMapping
    public List<AuditLog> getAllLogs() {
        return auditRepository.findAllByOrderByTimestampDesc();
    }
}