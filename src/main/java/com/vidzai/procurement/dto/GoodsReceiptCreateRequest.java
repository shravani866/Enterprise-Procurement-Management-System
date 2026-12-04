package com.vidzai.procurement.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

public record GoodsReceiptCreateRequest(
        @NotNull(message = "Purchase order ID is required")
        Long purchaseOrderId,

        Instant receivedAt,

        @Size(max = 100, message = "Delivery reference must not exceed 100 characters")
        String deliveryNoteRef,

        @Size(max = 2000, message = "Inspection notes must not exceed 2000 characters")
        String inspectionNotes,

        Long expectedPoVersion,

        @NotEmpty(message = "At least one receipt line item is required")
        @Valid
        List<GoodsReceiptItemRequest> items
) {
}
