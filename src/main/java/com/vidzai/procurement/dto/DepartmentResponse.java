package com.vidzai.procurement.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record DepartmentResponse(
        Long id,
        String code,
        String name,
        String costCenter,
        BigDecimal annualBudget,
        BigDecimal committedSpend,
        BigDecimal remainingBudget,
        boolean active,
        Instant createdAt
) {
}
