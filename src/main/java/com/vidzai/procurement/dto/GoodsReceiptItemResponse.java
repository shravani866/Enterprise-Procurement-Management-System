package com.vidzai.procurement.dto;

import java.math.BigDecimal;

public record GoodsReceiptItemResponse(
        Long id,
        Long poItemId,
        Integer lineNumber,
        String itemName,
        String unitOfMeasure,
        BigDecimal unitPrice,
        BigDecimal receivedAmount,
        Integer quantityOrdered,
        Integer previouslyReceivedQuantity,
        Integer quantityReceived,
        Integer quantityAccepted,
        Integer quantityRejected,
        Integer cumulativeReceivedQuantity,
        Integer remainingQuantity,
        String remarks
) {
}
