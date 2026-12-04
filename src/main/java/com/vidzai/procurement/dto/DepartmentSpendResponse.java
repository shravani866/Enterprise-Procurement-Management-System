package com.vidzai.procurement.dto;

import java.math.BigDecimal;

public record DepartmentSpendResponse(
        Long departmentId,
        String departmentCode,
        String departmentName,
        String costCenter,
        BigDecimal annualBudget,
        long purchaseOrderCount,
        BigDecimal totalSpend,
        BigDecimal receivedValue,
        BigDecimal budgetUtilizationPercentage,
        BigDecimal shareOfTotalSpendPercentage
) {
}
