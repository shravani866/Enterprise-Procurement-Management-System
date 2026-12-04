package com.vidzai.procurement.dto;

import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record POActionRequest(
        @Size(max = 500, message = "Reason must not exceed 500 characters")
        String reason,

        LocalDate expectedDeliveryDate
) {
}
