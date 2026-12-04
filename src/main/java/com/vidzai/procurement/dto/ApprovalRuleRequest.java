package com.vidzai.procurement.dto;

import com.vidzai.procurement.entity.enums.RoleName;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record ApprovalRuleRequest(
        @NotBlank(message = "Rule name is required")
        @Size(max = 150)
        String name,

        Long departmentId,
        Long categoryId,

        @NotNull(message = "Minimum amount is required")
        @DecimalMin(value = "0.00", message = "Minimum amount must be non-negative")
        BigDecimal minAmount,

        BigDecimal maxAmount,

        @NotNull(message = "Level order is required")
        @Min(value = 1, message = "Level order must be >= 1")
        Integer levelOrder,

        @NotNull(message = "Approver role is required")
        RoleName approverRole,

        RoleName escalationRole,

        @NotNull(message = "SLA hours is required")
        @Min(value = 1, message = "SLA hours must be >= 1")
        Integer slaHours,

        boolean active
) {
}
