package com.vidzai.procurement.dto;

import java.math.BigDecimal;

public record POItemResponse(
        Long id,
        Long requisitionItemId,
        Integer lineNumber,
        String itemName,
        String description,
        Integer quantityOrdered,
        Integer quantityReceived,
        Integer quantityPending,
        String unitOfMeasure,
        BigDecimal unitPrice,
        BigDecimal lineTotal
) {
}
