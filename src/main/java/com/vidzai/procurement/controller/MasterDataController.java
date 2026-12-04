package com.vidzai.procurement.controller;

import com.vidzai.procurement.dto.ApprovalRuleRequest;
import com.vidzai.procurement.dto.ApprovalRuleResponse;
import com.vidzai.procurement.dto.CategoryRequest;
import com.vidzai.procurement.dto.CategoryResponse;
import com.vidzai.procurement.dto.DepartmentRequest;
import com.vidzai.procurement.dto.DepartmentResponse;
import com.vidzai.procurement.service.MasterDataService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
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
@RequestMapping("/api/v1")
@Tag(name = "Master Data", description = "Departments, procurement categories, and configurable approval rules")
public class MasterDataController {

    private final MasterDataService masterDataService;

    public MasterDataController(MasterDataService masterDataService) {
        this.masterDataService = masterDataService;
    }

    // ---- Departments ----

    @GetMapping("/departments")
    @Operation(summary = "List all departments with committed and remaining budget")
    public ResponseEntity<List<DepartmentResponse>> listDepartments() {
        return ResponseEntity.ok(masterDataService.listDepartments());
    }

    @PostMapping("/departments")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Create a new department")
    public ResponseEntity<DepartmentResponse> createDepartment(
            @Valid @RequestBody DepartmentRequest request,
            @RequestHeader(value = "X-User", required = false) String actorUsername
    ) {
        DepartmentResponse created = masterDataService.createDepartment(request, actorUsername);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PutMapping("/departments/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Update an existing department")
    public ResponseEntity<DepartmentResponse> updateDepartment(
            @PathVariable Long id,
            @Valid @RequestBody DepartmentRequest request,
            @RequestHeader(value = "X-User", required = false) String actorUsername
    ) {
        return ResponseEntity.ok(masterDataService.updateDepartment(id, request, actorUsername));
    }

    // ---- Procurement Categories ----

    @GetMapping("/categories")
    @Operation(summary = "List all procurement categories")
    public ResponseEntity<List<CategoryResponse>> listCategories() {
        return ResponseEntity.ok(masterDataService.listCategories());
    }

    @PostMapping("/categories")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Create a new procurement category")
    public ResponseEntity<CategoryResponse> createCategory(
            @Valid @RequestBody CategoryRequest request,
            @RequestHeader(value = "X-User", required = false) String actorUsername
    ) {
        CategoryResponse created = masterDataService.createCategory(request, actorUsername);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PatchMapping("/categories/{id}/active")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Activate or deactivate a procurement category")
    public ResponseEntity<CategoryResponse> setCategoryActive(
            @PathVariable Long id,
            @RequestParam boolean active,
            @RequestHeader(value = "X-User", required = false) String actorUsername
    ) {
        return ResponseEntity.ok(masterDataService.setCategoryActive(id, active, actorUsername));
    }

    // ---- Approval Rules ----

    @GetMapping("/approval-rules")
    @Operation(summary = "List configurable multi-level approval rules")
    public ResponseEntity<List<ApprovalRuleResponse>> listApprovalRules() {
        return ResponseEntity.ok(masterDataService.listApprovalRules());
    }

    @PostMapping("/approval-rules")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Create a new approval hierarchy rule")
    public ResponseEntity<ApprovalRuleResponse> createApprovalRule(
            @Valid @RequestBody ApprovalRuleRequest request,
            @RequestHeader(value = "X-User", required = false) String actorUsername
    ) {
        ApprovalRuleResponse created = masterDataService.createApprovalRule(request, actorUsername);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PutMapping("/approval-rules/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Update an existing approval hierarchy rule")
    public ResponseEntity<ApprovalRuleResponse> updateApprovalRule(
            @PathVariable Long id,
            @Valid @RequestBody ApprovalRuleRequest request,
            @RequestHeader(value = "X-User", required = false) String actorUsername
    ) {
        return ResponseEntity.ok(masterDataService.updateApprovalRule(id, request, actorUsername));
    }

    @PatchMapping("/approval-rules/{id}/active")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Activate or deactivate an approval rule")
    public ResponseEntity<ApprovalRuleResponse> setApprovalRuleActive(
            @PathVariable Long id,
            @RequestParam boolean active,
            @RequestHeader(value = "X-User", required = false) String actorUsername
    ) {
        return ResponseEntity.ok(masterDataService.setApprovalRuleActive(id, active, actorUsername));
    }
}
