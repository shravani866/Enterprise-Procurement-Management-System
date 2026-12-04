package com.vidzai.procurement.dto;

import java.math.BigDecimal;

public record RequisitionItemResponse(
        Long id,
        Integer lineNumber,
        String itemName,
        String description,
        Integer quantity,
        String unitOfMeasure,
        BigDecimal unitPrice,
        BigDecimal lineTotal,
        Long suggestedSupplierId,
        String suggestedSupplierName
) {
}
