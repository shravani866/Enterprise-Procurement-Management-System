package com.vidzai.procurement.controller;

import com.vidzai.procurement.dto.AuditLogPageResponse;
import com.vidzai.procurement.dto.AuditLogResponse;
import com.vidzai.procurement.entity.enums.AuditAction;
import com.vidzai.procurement.service.AuditLogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/audit-logs")
@PreAuthorize("hasAnyRole('ADMIN', 'AUDITOR')")
@Tag(name = "Audit Logs", description = "Security and compliance audit trail query API (ADMIN and AUDITOR only)")
public class AuditLogController {

    private final AuditLogService auditLogService;

    public AuditLogController(AuditLogService auditLogService) {
        this.auditLogService = auditLogService;
    }

    @GetMapping
    @Operation(summary = "Search and filter audit log records with pagination")
    public ResponseEntity<AuditLogPageResponse> searchAuditLogs(
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) AuditAction action,
            @RequestParam(required = false) String actorUsername,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size
    ) {
        return ResponseEntity.ok(
                auditLogService.searchAuditLogs(entityType, action, actorUsername, startDate, endDate, q, page, size)
        );
    }

    @GetMapping("/{id}")
    @Operation(summary = "Retrieve a single audit log entry by ID")
    public ResponseEntity<AuditLogResponse> getAuditLog(@PathVariable Long id) {
        return ResponseEntity.ok(auditLogService.getAuditLog(id));
    }
}
