package com.vidzai.procurement.controller;

import com.vidzai.procurement.dto.ApprovalActionRequest;
import com.vidzai.procurement.dto.ReassignmentRequest;
import com.vidzai.procurement.dto.RequisitionResponse;
import com.vidzai.procurement.dto.WorkflowInboxItemResponse;
import com.vidzai.procurement.service.workflow.WorkflowAutomationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/approvals")
@Tag(name = "Approval Workflow", description = "Pending approval inbox, decisions, escalation, and reassignment")
public class ApprovalWorkflowController {

    private final WorkflowAutomationService workflowAutomationService;

    public ApprovalWorkflowController(WorkflowAutomationService workflowAutomationService) {
        this.workflowAutomationService = workflowAutomationService;
    }

    @GetMapping("/pending")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT_MANAGER', 'APPROVER')")
    @Operation(summary = "List pending approval steps for the current approver")
    public ResponseEntity<List<WorkflowInboxItemResponse>> getPendingInbox(
            @RequestHeader(value = "X-User", required = false) String actorUsername
    ) {
        return ResponseEntity.ok(workflowAutomationService.getPendingInbox(actorUsername));
    }

    @PostMapping("/{stepId}/approve")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT_MANAGER', 'APPROVER')")
    @Operation(summary = "Approve an active workflow step")
    public ResponseEntity<RequisitionResponse> approveStep(
            @PathVariable Long stepId,
            @Valid @RequestBody(required = false) ApprovalActionRequest request,
            @RequestHeader(value = "X-User", required = false) String actorUsername
    ) {
        String comments = request != null ? request.comments() : null;
        return ResponseEntity.ok(workflowAutomationService.approveStep(stepId, actorUsername, comments));
    }

    @PostMapping("/{stepId}/reject")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT_MANAGER', 'APPROVER')")
    @Operation(summary = "Reject an active workflow step")
    public ResponseEntity<RequisitionResponse> rejectStep(
            @PathVariable Long stepId,
            @Valid @RequestBody ApprovalActionRequest request,
            @RequestHeader(value = "X-User", required = false) String actorUsername
    ) {
        return ResponseEntity.ok(workflowAutomationService.rejectStep(stepId, actorUsername, request.comments()));
    }

    @PostMapping("/{stepId}/return-for-changes")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT_MANAGER', 'APPROVER')")
    @Operation(summary = "Return requisition to requester for changes")
    public ResponseEntity<RequisitionResponse> returnForChanges(
            @PathVariable Long stepId,
            @Valid @RequestBody ApprovalActionRequest request,
            @RequestHeader(value = "X-User", required = false) String actorUsername
    ) {
        return ResponseEntity.ok(workflowAutomationService.returnForChanges(stepId, actorUsername, request.comments()));
    }

    @PostMapping("/{stepId}/escalate")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT_MANAGER', 'APPROVER')")
    @Operation(summary = "Escalate an active workflow step")
    public ResponseEntity<RequisitionResponse> escalateStep(
            @PathVariable Long stepId,
            @Valid @RequestBody(required = false) ApprovalActionRequest request,
            @RequestHeader(value = "X-User", required = false) String actorUsername
    ) {
        String reason = request != null ? request.comments() : null;
        return ResponseEntity.ok(workflowAutomationService.escalateStep(stepId, actorUsername, reason));
    }

    @PostMapping("/{stepId}/reassign")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT_MANAGER')")
    @Operation(summary = "Reassign or delegate an active workflow step to another approver")
    public ResponseEntity<RequisitionResponse> reassignStep(
            @PathVariable Long stepId,
            @Valid @RequestBody ReassignmentRequest request,
            @RequestHeader(value = "X-User", required = false) String actorUsername
    ) {
        return ResponseEntity.ok(workflowAutomationService.reassignStep(
                stepId, actorUsername, request.targetApproverId(), request.reason()));
    }

    @PostMapping("/process-timeouts")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT_MANAGER')")
    @Operation(summary = "Run SLA timeout check and escalate overdue steps")
    public ResponseEntity<Map<String, Integer>> processTimeouts() {
        int processedCount = workflowAutomationService.processTimedOutSteps();
        return ResponseEntity.ok(Map.of("processedCount", processedCount));
    }
}
