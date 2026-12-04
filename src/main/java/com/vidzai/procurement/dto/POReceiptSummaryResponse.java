package com.vidzai.procurement.dto;

import com.vidzai.procurement.entity.enums.POStatus;
import java.math.BigDecimal;
import java.util.List;

public record POReceiptSummaryResponse(
        Long purchaseOrderId,
        String poNumber,
        POStatus status,
        Long version,
        String supplierName,
        String currency,
        BigDecimal totalOrderAmount,
        BigDecimal totalReceivedValue,
        BigDecimal outstandingValue,
        Integer totalOrderedQuantity,
        Integer totalReceivedQuantity,
        Integer totalRemainingQuantity,
        BigDecimal fulfillmentPercentage,
        List<POItemReceiptStatusResponse> items,
        List<GoodsReceiptResponse> receipts
) {
}
