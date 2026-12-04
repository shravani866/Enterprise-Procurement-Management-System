package com.vidzai.procurement.controller;

import com.vidzai.procurement.dto.ComplianceDocRequest;
import com.vidzai.procurement.dto.SupplierRatingRequest;
import com.vidzai.procurement.dto.SupplierRequest;
import com.vidzai.procurement.dto.SupplierResponse;
import com.vidzai.procurement.dto.SupplierStatusActionRequest;
import com.vidzai.procurement.entity.enums.SupplierStatus;
import com.vidzai.procurement.service.SupplierService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.HttpStatus;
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
@RequestMapping("/api/v1/suppliers")
@Tag(name = "Suppliers", description = "Supplier onboarding, validation, compliance, and performance management")
public class SupplierController {

    private final SupplierService supplierService;

    public SupplierController(SupplierService supplierService) {
        this.supplierService = supplierService;
    }

    @GetMapping
    @Operation(summary = "List suppliers with optional status filter")
    public ResponseEntity<List<SupplierResponse>> listSuppliers(
            @RequestParam(required = false) SupplierStatus status
    ) {
        return ResponseEntity.ok(supplierService.listSuppliers(status));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get supplier profile and compliance documents")
    public ResponseEntity<SupplierResponse> getSupplier(@PathVariable Long id) {
        return ResponseEntity.ok(supplierService.getSupplier(id));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPPLIER_MANAGER')")
    @Operation(summary = "Register a new supplier")
    public ResponseEntity<SupplierResponse> registerSupplier(
            @Valid @RequestBody SupplierRequest request,
            @RequestHeader(value = "X-User", required = false) String actorUsername
    ) {
        SupplierResponse created = supplierService.registerSupplier(request, actorUsername);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPPLIER_MANAGER')")
    @Operation(summary = "Update supplier profile")
    public ResponseEntity<SupplierResponse> updateSupplier(
            @PathVariable Long id,
            @Valid @RequestBody SupplierRequest request,
            @RequestHeader(value = "X-User", required = false) String actorUsername
    ) {
        return ResponseEntity.ok(supplierService.updateSupplier(id, request, actorUsername));
    }

    @PostMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPPLIER_MANAGER')")
    @Operation(summary = "Change supplier lifecycle status (activate, reject, suspend, blacklist)")
    public ResponseEntity<SupplierResponse> changeStatus(
            @PathVariable Long id,
            @Valid @RequestBody SupplierStatusActionRequest request,
            @RequestHeader(value = "X-User", required = false) String actorUsername
    ) {
        return ResponseEntity.ok(supplierService.changeStatus(id, request, actorUsername));
    }

    @PatchMapping("/{id}/rating")
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPPLIER_MANAGER')")
    @Operation(summary = "Update supplier performance rating and on-time delivery rate")
    public ResponseEntity<SupplierResponse> updateRating(
            @PathVariable Long id,
            @Valid @RequestBody SupplierRatingRequest request,
            @RequestHeader(value = "X-User", required = false) String actorUsername
    ) {
        return ResponseEntity.ok(supplierService.updatePerformanceRating(id, request, actorUsername));
    }

    @PostMapping("/{id}/compliance-docs")
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPPLIER_MANAGER')")
    @Operation(summary = "Add a compliance document to a supplier")
    public ResponseEntity<SupplierResponse> addComplianceDocument(
            @PathVariable Long id,
            @Valid @RequestBody ComplianceDocRequest request,
            @RequestHeader(value = "X-User", required = false) String actorUsername
    ) {
        SupplierResponse updated = supplierService.addComplianceDocument(id, request, actorUsername);
        return ResponseEntity.status(HttpStatus.CREATED).body(updated);
    }

    @PostMapping("/{id}/compliance-docs/{docId}/verify")
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPPLIER_MANAGER')")
    @Operation(summary = "Verify an existing supplier compliance document")
    public ResponseEntity<SupplierResponse> verifyComplianceDocument(
            @PathVariable Long id,
            @PathVariable Long docId,
            @RequestHeader(value = "X-User", required = false) String actorUsername
    ) {
        return ResponseEntity.ok(supplierService.verifyComplianceDocument(id, docId, actorUsername));
    }
}
