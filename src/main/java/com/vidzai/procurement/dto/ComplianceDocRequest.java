package com.vidzai.procurement.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record ComplianceDocRequest(
        @NotBlank(message = "Document type is required")
        @Size(max = 60)
        String docType,

        @NotBlank(message = "Document number is required")
        @Size(max = 100)
        String docNumber,

        @Size(max = 500)
        String documentUrl,

        LocalDate issuedAt,
        LocalDate expiresAt,
        boolean verified,

        @Size(max = 500)
        String notes
) {
}
