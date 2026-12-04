package com.vidzai.procurement.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;

public record RequisitionRequest(
        @NotBlank(message = "Title is required")
        @Size(max = 200)
        String title,

        String description,

        @NotNull(message = "Department is required")
        Long departmentId,

        @NotNull(message = "Procurement category is required")
        Long categoryId,

        Long preferredSupplierId,

        @Size(min = 3, max = 3, message = "Currency must be a 3-letter ISO code")
        String currency,

        LocalDate neededByDate,

        @NotEmpty(message = "At least one requisition line item is required")
        @Valid
        List<RequisitionItemRequest> items
) {
}
