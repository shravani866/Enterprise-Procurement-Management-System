package com.vidzai.procurement.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record ProcurementKpiSummaryResponse(
        LocalDate startDate,
        LocalDate endDate,
        BigDecimal totalSpend,
        BigDecimal totalReceivedValue,
        BigDecimal outstandingSpend,
        BigDecimal averagePoValue,
        long totalPurchaseOrders,
        long draftPurchaseOrders,
        long pendingPurchaseOrders,
        long completedPurchaseOrders,
        long cancelledPurchaseOrders,
        long totalGoodsReceipts,
        long completeReceipts,
        long partialReceipts,
        long discrepancyReceipts,
        long totalUnitsOrdered,
        long totalUnitsReceived,
        long totalUnitsAccepted,
        long totalUnitsRejected,
        BigDecimal fulfillmentRatePercentage,
        BigDecimal qualityAcceptanceRatePercentage,
        long activeSuppliers
) {
}
