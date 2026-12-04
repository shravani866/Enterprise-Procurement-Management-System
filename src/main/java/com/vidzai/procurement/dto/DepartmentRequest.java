package com.vidzai.procurement.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record DepartmentRequest(
        @NotBlank(message = "Department code is required")
        @Size(max = 30)
        String code,

        @NotBlank(message = "Department name is required")
        @Size(max = 120)
        String name,

        @NotBlank(message = "Cost center is required")
        @Size(max = 50)
        String costCenter,

        @NotNull(message = "Annual budget is required")
        @DecimalMin(value = "0.00", message = "Annual budget must be non-negative")
        BigDecimal annualBudget,

        boolean active
) {
}
