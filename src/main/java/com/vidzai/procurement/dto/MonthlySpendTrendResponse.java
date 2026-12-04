package com.vidzai.procurement.dto;

import java.math.BigDecimal;

public record MonthlySpendTrendResponse(
        int year,
        int month,
        String yearMonth,
        long purchaseOrderCount,
        BigDecimal totalSpend,
        long goodsReceiptCount,
        BigDecimal receivedValue
) {
}
