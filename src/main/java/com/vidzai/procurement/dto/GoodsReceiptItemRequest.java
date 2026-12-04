package com.vidzai.procurement.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record GoodsReceiptItemRequest(
        @NotNull(message = "PO item ID is required")
        Long poItemId,

        @NotNull(message = "Received quantity is required")
        @Min(value = 1, message = "Received quantity must be greater than zero")
        Integer quantityReceived,

        @Min(value = 0, message = "Accepted quantity cannot be negative")
        Integer quantityAccepted,

        @Min(value = 0, message = "Rejected quantity cannot be negative")
        Integer quantityRejected,

        @Size(max = 500, message = "Remarks must not exceed 500 characters")
        String remarks
) {
}
