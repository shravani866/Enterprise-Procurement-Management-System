package com.vidzai.procurement.controller;

import com.vidzai.procurement.dto.AuditLogResponse;
import com.vidzai.procurement.dto.POActionRequest;
import com.vidzai.procurement.dto.PurchaseOrderCreateRequest;
import com.vidzai.procurement.dto.PurchaseOrderResponse;
import com.vidzai.procurement.dto.PurchaseOrderUpdateRequest;
import com.vidzai.procurement.entity.enums.POStatus;
import com.vidzai.procurement.service.PurchaseOrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.LocalDate;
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
@RequestMapping("/api/v1/purchase-orders")
@Tag(name = "Purchase Orders", description = "Purchase order generation, lifecycle transitions, and audit history")
public class PurchaseOrderController {

    private final PurchaseOrderService purchaseOrderService;

    public PurchaseOrderController(PurchaseOrderService purchaseOrderService) {
        this.purchaseOrderService = purchaseOrderService;
    }

    @GetMapping
    @Operation(summary = "List purchase orders with optional status, supplier, or department filters")
    public ResponseEntity<List<PurchaseOrderResponse>> listPurchaseOrders(
            @RequestParam(required = false) POStatus status,
            @RequestParam(required = false) Long supplierId,
            @RequestParam(required = false) Long departmentId
    ) {
        return ResponseEntity.ok(purchaseOrderService.listPurchaseOrders(status, supplierId, departmentId));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Retrieve purchase order details and line items")
    public ResponseEntity<PurchaseOrderResponse> getPurchaseOrder(@PathVariable Long id) {
        return ResponseEntity.ok(purchaseOrderService.getPurchaseOrder(id));
    }

    @GetMapping("/{id}/history")
    @Operation(summary = "Retrieve purchase order status and audit history")
    public ResponseEntity<List<AuditLogResponse>> getHistory(@PathVariable Long id) {
        return ResponseEntity.ok(purchaseOrderService.getHistory(id));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT_MANAGER')")
    @Operation(summary = "Generate a purchase order from an approved requisition")
    public ResponseEntity<PurchaseOrderResponse> generateFromRequisition(
            @Valid @RequestBody PurchaseOrderCreateRequest request,
            @RequestHeader(value = "X-User", required = false) String actorUsername
    ) {
        PurchaseOrderResponse created = purchaseOrderService.generateFromRequisition(request, actorUsername);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PostMapping("/from-requisition/{requisitionId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT_MANAGER')")
    @Operation(summary = "Generate a purchase order directly from an approved requisition ID")
    public ResponseEntity<PurchaseOrderResponse> generateByRequisitionId(
            @PathVariable Long requisitionId,
            @Valid @RequestBody(required = false) PurchaseOrderUpdateRequest details,
            @RequestHeader(value = "X-User", required = false) String actorUsername
    ) {
        PurchaseOrderCreateRequest request = new PurchaseOrderCreateRequest(
                requisitionId,
                details != null ? details.supplierId() : null,
                details != null ? details.paymentTerms() : null,
                details != null ? details.shippingAddress() : null,
                details != null ? details.expectedDeliveryDate() : null
        );
        PurchaseOrderResponse created = purchaseOrderService.generateFromRequisition(request, actorUsername);
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/v1/purchase-orders/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT_MANAGER')")
    @Operation(summary = "Update commercial details or supplier on a DRAFT purchase order")
    public ResponseEntity<PurchaseOrderResponse> updateDraftOrder(
            @PathVariable Long id,
            @Valid @RequestBody PurchaseOrderUpdateRequest request,
            @RequestHeader(value = "X-User", required = false) String actorUsername
    ) {
        return ResponseEntity.ok(purchaseOrderService.updateDraftOrder(id, request, actorUsername));
    }

    @PostMapping("/{id}/issue")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT_MANAGER')")
    @Operation(summary = "Issue a DRAFT purchase order to its supplier")
    public ResponseEntity<PurchaseOrderResponse> issueOrder(
            @PathVariable Long id,
            @RequestHeader(value = "X-User", required = false) String actorUsername
    ) {
        return ResponseEntity.ok(purchaseOrderService.issueOrder(id, actorUsername));
    }

    @PostMapping("/{id}/acknowledge")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT_MANAGER')")
    @Operation(summary = "Acknowledge an ISSUED purchase order")
    public ResponseEntity<PurchaseOrderResponse> acknowledgeOrder(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) POActionRequest request,
            @RequestHeader(value = "X-User", required = false) String actorUsername
    ) {
        LocalDate expectedDate = request != null ? request.expectedDeliveryDate() : null;
        return ResponseEntity.ok(purchaseOrderService.acknowledgeOrder(id, expectedDate, actorUsername));
    }

    @PostMapping("/{id}/close")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT_MANAGER')")
    @Operation(summary = "Close a RECEIVED purchase order")
    public ResponseEntity<PurchaseOrderResponse> closeOrder(
            @PathVariable Long id,
            @RequestHeader(value = "X-User", required = false) String actorUsername
    ) {
        return ResponseEntity.ok(purchaseOrderService.closeOrder(id, actorUsername));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT_MANAGER')")
    @Operation(summary = "Cancel a purchase order before goods receipt")
    public ResponseEntity<PurchaseOrderResponse> cancelOrder(
            @PathVariable Long id,
            @Valid @RequestBody POActionRequest request,
            @RequestHeader(value = "X-User", required = false) String actorUsername
    ) {
        return ResponseEntity.ok(purchaseOrderService.cancelOrder(id, request.reason(), actorUsername));
    }
}
