package com.vidzai.procurement.dto;

import com.vidzai.procurement.entity.enums.POStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record PurchaseOrderResponse(
        Long id,
        String poNumber,
        Long requisitionId,
        String requisitionNumber,
        Long supplierId,
        String supplierCode,
        String supplierName,
        Long departmentId,
        String departmentName,
        String buyerUsername,
        POStatus status,
        BigDecimal totalAmount,
        String currency,
        String paymentTerms,
        String shippingAddress,
        LocalDate expectedDeliveryDate,
        Instant issuedAt,
        Instant acknowledgedAt,
        Instant closedAt,
        String cancellationReason,
        Long version,
        BigDecimal fulfillmentPercentage,
        List<POItemResponse> items,
        Instant createdAt,
        Instant updatedAt
) {
}
