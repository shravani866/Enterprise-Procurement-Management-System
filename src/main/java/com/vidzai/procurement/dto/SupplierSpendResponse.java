package com.vidzai.procurement.dto;

import com.vidzai.procurement.entity.enums.SupplierStatus;
import java.math.BigDecimal;

public record SupplierSpendResponse(
        Long supplierId,
        String supplierCode,
        String supplierName,
        SupplierStatus supplierStatus,
        long purchaseOrderCount,
        BigDecimal totalSpend,
        BigDecimal receivedValue,
        BigDecimal shareOfTotalSpendPercentage
) {
}
