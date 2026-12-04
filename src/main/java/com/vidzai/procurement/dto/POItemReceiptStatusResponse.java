package com.vidzai.procurement.dto;

import java.math.BigDecimal;

public record POItemReceiptStatusResponse(
        Long poItemId,
        Integer lineNumber,
        String itemName,
        String unitOfMeasure,
        BigDecimal unitPrice,
        Integer quantityOrdered,
        Integer quantityReceived,
        Integer quantityRemaining,
        BigDecimal lineTotal,
        BigDecimal receivedValue,
        BigDecimal remainingValue
) {
}
