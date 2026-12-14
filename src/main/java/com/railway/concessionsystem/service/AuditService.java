package com.railway.concessionsystem.service;

import com.railway.concessionsystem.model.AuditLog;
import com.railway.concessionsystem.repository.AuditRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * PHASE 1 (FINAL HARDENING): every audit event is now written to BOTH the
 * audit_log table (unchanged) AND a dedicated "AUDIT" SLF4J logger, which
 * logback-spring.xml routes to its own rotating logs/audit.log file,
 * separate from ordinary application logs. This gives ops a plain-text
 * audit trail they can tail/ship even if the database is temporarily
 * unavailable, without changing what callers of log(...) see or do.
 *
 * Never pass password/JWT/OTP values into `details` - this class logs
 * whatever it's given verbatim, so keeping secrets out is the caller's
 * responsibility (every existing caller already does this correctly).
 */
@Service
public class AuditService {

    private static final Logger AUDIT_LOGGER = LoggerFactory.getLogger("AUDIT");

    @Autowired
    private AuditRepository auditRepository;

    public void log(String action,
                    String performedBy,
                    String entityType,
                    String entityId,
                    String details) {

        AuditLog log = new AuditLog(
                action,
                performedBy,
                entityType,
                entityId,
                details
        );

        auditRepository.save(log);

        AUDIT_LOGGER.info("action={} performedBy={} entityType={} entityId={} details={}",
                action, performedBy, entityType, entityId, details);
    }
}