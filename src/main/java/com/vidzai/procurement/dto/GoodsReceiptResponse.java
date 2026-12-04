package com.vidzai.procurement.dto;

import com.vidzai.procurement.entity.enums.GoodsReceiptStatus;
import com.vidzai.procurement.entity.enums.POStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record GoodsReceiptResponse(
        Long id,
        String receiptNumber,
        Long purchaseOrderId,
        String poNumber,
        POStatus purchaseOrderStatus,
        Long poVersion,
        Long supplierId,
        String supplierName,
        String receivedByUsername,
        Instant receivedAt,
        String deliveryNoteRef,
        GoodsReceiptStatus status,
        String inspectionNotes,
        BigDecimal totalReceivedValue,
        List<GoodsReceiptItemResponse> items,
        Instant createdAt
) {
}
