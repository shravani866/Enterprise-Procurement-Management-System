package com.vidzai.procurement.dto;

import com.vidzai.procurement.entity.enums.GoodsReceiptStatus;
import com.vidzai.procurement.entity.enums.POStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

public record OrderAndReceiptStatsResponse(
        LocalDate startDate,
        LocalDate endDate,
        long totalPurchaseOrders,
        long pendingPurchaseOrders,
        long completedPurchaseOrders,
        long cancelledPurchaseOrders,
        Map<POStatus, Long> poStatusBreakdown,
        BigDecimal totalCommittedSpend,
        BigDecimal pendingOrderValue,
        BigDecimal completedOrderValue,
        BigDecimal averageOrderValue,
        long totalGoodsReceipts,
        Map<GoodsReceiptStatus, Long> receiptStatusBreakdown,
        long totalUnitsOrdered,
        long totalUnitsReceived,
        long totalUnitsPending,
        long totalUnitsAccepted,
        long totalUnitsRejected,
        BigDecimal totalReceivedValue,
        BigDecimal fulfillmentRatePercentage,
        BigDecimal qualityAcceptanceRatePercentage,
        BigDecimal discrepancyRatePercentage
) {
}
