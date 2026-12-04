package com.vidzai.procurement.dto;

import java.math.BigDecimal;

public record CategorySpendResponse(
        Long categoryId,
        String categoryCode,
        String categoryName,
        long purchaseOrderCount,
        BigDecimal totalSpend,
        BigDecimal receivedValue,
        BigDecimal shareOfTotalSpendPercentage
) {
}
