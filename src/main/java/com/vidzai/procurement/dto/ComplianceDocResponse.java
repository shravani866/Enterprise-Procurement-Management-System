package com.vidzai.procurement.dto;

import java.time.Instant;
import java.time.LocalDate;

public record ComplianceDocResponse(
        Long id,
        String docType,
        String docNumber,
        String documentUrl,
        LocalDate issuedAt,
        LocalDate expiresAt,
        boolean verified,
        String verifiedByUsername,
        String notes,
        Instant createdAt
) {
}
