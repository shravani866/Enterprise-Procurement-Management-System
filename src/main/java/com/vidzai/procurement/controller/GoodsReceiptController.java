package com.vidzai.procurement.controller;

import com.vidzai.procurement.dto.GoodsReceiptCreateRequest;
import com.vidzai.procurement.dto.GoodsReceiptResponse;
import com.vidzai.procurement.dto.POReceiptSummaryResponse;
import com.vidzai.procurement.entity.enums.GoodsReceiptStatus;
import com.vidzai.procurement.service.GoodsReceiptService;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/v1/goods-receipts")
@Tag(name = "Goods Receipts", description = "Goods receipt registration, cumulative quantity tracking, and PO fulfillment")
public class GoodsReceiptController {

    private final GoodsReceiptService goodsReceiptService;

    public GoodsReceiptController(GoodsReceiptService goodsReceiptService) {
        this.goodsReceiptService = goodsReceiptService;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT_MANAGER')")
    @Operation(summary = "Record a goods receipt against an issued, acknowledged, or partially received purchase order")
    public ResponseEntity<GoodsReceiptResponse> recordGoodsReceipt(
            @Valid @RequestBody GoodsReceiptCreateRequest request,
            @RequestHeader(value = "X-User", required = false) String actorUsername
    ) {
        GoodsReceiptResponse created = goodsReceiptService.recordGoodsReceipt(request, actorUsername);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping
    @Operation(summary = "List goods receipts with optional purchase order ID or status filters")
    public ResponseEntity<List<GoodsReceiptResponse>> listGoodsReceipts(
            @RequestParam(required = false) Long purchaseOrderId,
            @RequestParam(required = false) GoodsReceiptStatus status
    ) {
        return ResponseEntity.ok(goodsReceiptService.listGoodsReceipts(purchaseOrderId, status));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Retrieve a goods receipt by ID")
    public ResponseEntity<GoodsReceiptResponse> getGoodsReceipt(@PathVariable Long id) {
        return ResponseEntity.ok(goodsReceiptService.getGoodsReceipt(id));
    }

    @GetMapping("/purchase-order/{purchaseOrderId}")
    @Operation(summary = "List all goods receipts recorded for a purchase order")
    public ResponseEntity<List<GoodsReceiptResponse>> listReceiptsForPurchaseOrder(
            @PathVariable Long purchaseOrderId
    ) {
        return ResponseEntity.ok(goodsReceiptService.listReceiptsForPurchaseOrder(purchaseOrderId));
    }

    @GetMapping("/purchase-order/{purchaseOrderId}/summary")
    @Operation(summary = "View received and outstanding quantities and values for a purchase order")
    public ResponseEntity<POReceiptSummaryResponse> getPurchaseOrderReceiptSummary(
            @PathVariable Long purchaseOrderId
    ) {
        return ResponseEntity.ok(goodsReceiptService.getPurchaseOrderReceiptSummary(purchaseOrderId));
    }
}
