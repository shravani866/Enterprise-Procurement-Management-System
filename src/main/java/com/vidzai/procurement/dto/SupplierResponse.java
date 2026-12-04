package com.vidzai.procurement.dto;

import com.vidzai.procurement.entity.enums.SupplierStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record SupplierResponse(
        Long id,
        String supplierCode,
        String name,
        String taxId,
        String contactName,
        String contactEmail,
        String contactPhone,
        String address,
        String country,
        SupplierStatus status,
        String statusReason,
        BigDecimal rating,
        BigDecimal onTimeDeliveryRate,
        boolean complianceVerified,
        String complianceDocsSummary,
        List<ComplianceDocResponse> complianceDocs,
        Instant createdAt,
        Instant updatedAt
) {
}
