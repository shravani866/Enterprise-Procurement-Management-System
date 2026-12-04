package com.vidzai.procurement.dto;

import com.vidzai.procurement.entity.enums.RoleName;
import java.math.BigDecimal;
import java.time.Instant;

public record ApprovalRuleResponse(
        Long id,
        String name,
        Long departmentId,
        String departmentName,
        Long categoryId,
        String categoryName,
        BigDecimal minAmount,
        BigDecimal maxAmount,
        Integer levelOrder,
        RoleName approverRole,
        RoleName escalationRole,
        Integer slaHours,
        boolean active,
        Instant createdAt
) {
}
