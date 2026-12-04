package com.vidzai.procurement.controller.ui;

import com.vidzai.procurement.dto.AuditLogPageResponse;
import com.vidzai.procurement.entity.enums.AuditAction;
import com.vidzai.procurement.exception.BusinessRuleException;
import com.vidzai.procurement.service.AuditLogService;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
@RequestMapping("/ui/audit-logs")
@PreAuthorize("hasAnyRole('ADMIN', 'AUDITOR')")
public class AuditLogUiController {

    private final AuditLogService auditLogService;

    public AuditLogUiController(AuditLogService auditLogService) {
        this.auditLogService = auditLogService;
    }

    @GetMapping
    public String viewAuditLogs(
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) AuditAction action,
            @RequestParam(required = false) String actorUsername,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size,
            Model model
    ) {
        LocalDate effectiveStart = startDate;
        LocalDate effectiveEnd = endDate;
        AuditLogPageResponse auditPage;
        try {
            auditPage = auditLogService.searchAuditLogs(
                    entityType, action, actorUsername, effectiveStart, effectiveEnd, q, page, size);
        } catch (BusinessRuleException ex) {
            model.addAttribute("errorMessage", ex.getMessage());
            effectiveStart = null;
            effectiveEnd = null;
            auditPage = auditLogService.searchAuditLogs(entityType, action, actorUsername, null, null, q, 0, size);
        }

        model.addAttribute("auditPage", auditPage);
        model.addAttribute("auditLogs", auditPage.content());
        model.addAttribute("entityTypes", auditLogService.listDistinctEntityTypes());
        model.addAttribute("actions", AuditAction.values());
        model.addAttribute("selectedEntityType", entityType);
        model.addAttribute("selectedAction", action);
        model.addAttribute("actorUsername", actorUsername);
        model.addAttribute("startDate", effectiveStart);
        model.addAttribute("endDate", effectiveEnd);
        model.addAttribute("searchQuery", q);
        return "audit-logs/list";
    }
}
