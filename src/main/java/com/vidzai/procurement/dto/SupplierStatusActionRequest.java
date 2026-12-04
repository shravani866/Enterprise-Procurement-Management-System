package com.vidzai.procurement.dto;

import com.vidzai.procurement.entity.enums.SupplierStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record SupplierStatusActionRequest(
        @NotNull(message = "Target supplier status is required")
        SupplierStatus targetStatus,

        @Size(max = 500)
        String reason
) {
}
