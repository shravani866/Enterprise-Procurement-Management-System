package com.vidzai.procurement.controller;

import com.vidzai.procurement.dto.ApprovalStepResponse;
import com.vidzai.procurement.dto.RequisitionRequest;
import com.vidzai.procurement.dto.RequisitionResponse;
import com.vidzai.procurement.service.RequisitionService;
import com.vidzai.procurement.service.workflow.WorkflowAutomationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/v1/requisitions")
@Tag(name = "Purchase Requisitions", description = "Create, edit, submit, cancel, and inspect purchase requisitions")
public class RequisitionController {

    private final RequisitionService requisitionService;
    private final WorkflowAutomationService workflowAutomationService;

    public RequisitionController(
            RequisitionService requisitionService,
            WorkflowAutomationService workflowAutomationService
    ) {
        this.requisitionService = requisitionService;
        this.workflowAutomationService = workflowAutomationService;
    }

    @GetMapping
    @Operation(summary = "List all requisitions or filter to current user's requests")
    public ResponseEntity<List<RequisitionResponse>> listRequisitions(
            @RequestParam(defaultValue = "false") boolean mine,
            @RequestHeader(value = "X-User", required = false) String actorUsername
    ) {
        List<RequisitionResponse> results = mine
                ? requisitionService.listMyRequisitions(actorUsername)
                : requisitionService.listAll();
        return ResponseEntity.ok(results);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get requisition details with line items and approval steps")
    public ResponseEntity<RequisitionResponse> getRequisition(@PathVariable Long id) {
        return ResponseEntity.ok(requisitionService.getRequisition(id));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'REQUESTER', 'APPROVER', 'PROCUREMENT_MANAGER')")
    @Operation(summary = "Create a draft purchase requisition")
    public ResponseEntity<RequisitionResponse> createDraft(
            @Valid @RequestBody RequisitionRequest request,
            @RequestHeader(value = "X-User", required = false) String actorUsername
    ) {
        RequisitionResponse created = requisitionService.createDraft(request, actorUsername);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'REQUESTER', 'APPROVER', 'PROCUREMENT_MANAGER')")
    @Operation(summary = "Update a draft or returned purchase requisition")
    public ResponseEntity<RequisitionResponse> updateRequisition(
            @PathVariable Long id,
            @Valid @RequestBody RequisitionRequest request,
            @RequestHeader(value = "X-User", required = false) String actorUsername
    ) {
        return ResponseEntity.ok(requisitionService.updateRequisition(id, request, actorUsername));
    }

    @PostMapping("/{id}/submit")
    @PreAuthorize("hasAnyRole('ADMIN', 'REQUESTER', 'APPROVER', 'PROCUREMENT_MANAGER')")
    @Operation(summary = "Submit a requisition and route it through configured approval rules")
    public ResponseEntity<RequisitionResponse> submitRequisition(
            @PathVariable Long id,
            @RequestHeader(value = "X-User", required = false) String actorUsername
    ) {
        return ResponseEntity.ok(workflowAutomationService.submitAndRoute(id, actorUsername));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('ADMIN', 'REQUESTER', 'APPROVER', 'PROCUREMENT_MANAGER')")
    @Operation(summary = "Cancel a requisition")
    public ResponseEntity<RequisitionResponse> cancelRequisition(
            @PathVariable Long id,
            @RequestParam(required = false) String reason,
            @RequestHeader(value = "X-User", required = false) String actorUsername
    ) {
        return ResponseEntity.ok(requisitionService.cancelRequisition(id, reason, actorUsername));
    }

    @GetMapping("/{id}/approval-steps")
    @Operation(summary = "Get ordered approval timeline for a requisition")
    public ResponseEntity<List<ApprovalStepResponse>> getApprovalSteps(@PathVariable Long id) {
        return ResponseEntity.ok(workflowAutomationService.getApprovalTimeline(id));
    }
}
