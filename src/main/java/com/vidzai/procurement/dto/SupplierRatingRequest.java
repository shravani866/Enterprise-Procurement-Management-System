package com.vidzai.procurement.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record SupplierRatingRequest(
        @NotNull(message = "Rating is required")
        @DecimalMin(value = "0.00", message = "Rating must be >= 0.00")
        @DecimalMax(value = "5.00", message = "Rating must be <= 5.00")
        BigDecimal rating,

        @NotNull(message = "On-time delivery rate is required")
        @DecimalMin(value = "0.00", message = "On-time delivery rate must be >= 0.00")
        @DecimalMax(value = "100.00", message = "On-time delivery rate must be <= 100.00")
        BigDecimal onTimeDeliveryRate
) {
}
