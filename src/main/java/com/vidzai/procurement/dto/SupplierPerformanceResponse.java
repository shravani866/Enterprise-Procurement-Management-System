package com.vidzai.procurement.dto;

import com.vidzai.procurement.entity.enums.SupplierStatus;
import java.math.BigDecimal;

public record SupplierPerformanceResponse(
        Long supplierId,
        String supplierCode,
        String supplierName,
        SupplierStatus status,
        boolean complianceVerified,
        BigDecimal rating,
        BigDecimal onTimeDeliveryPercentage,
        BigDecimal configuredOnTimeDeliveryRate,
        BigDecimal measuredOnTimeDeliveryRate,
        long evaluatedDeliveries,
        long onTimeDeliveries,
        long totalPurchaseOrders,
        long pendingPurchaseOrders,
        long completedPurchaseOrders,
        long cancelledPurchaseOrders,
        BigDecimal totalSpend,
        long totalOrderedUnits,
        long totalReceivedUnits,
        BigDecimal fulfillmentRatePercentage,
        long totalGoodsReceipts,
        long acceptedUnits,
        long rejectedUnits,
        BigDecimal qualityAcceptanceRatePercentage
) {
}
