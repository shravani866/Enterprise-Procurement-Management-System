package com.vidzai.procurement.dto;

import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record PurchaseOrderUpdateRequest(
        Long supplierId,

        @Size(max = 100, message = "Payment terms must not exceed 100 characters")
        String paymentTerms,

        @Size(max = 500, message = "Shipping address must not exceed 500 characters")
        String shippingAddress,

        LocalDate expectedDeliveryDate
) {
}
