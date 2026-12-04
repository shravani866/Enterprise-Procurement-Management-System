package com.vidzai.procurement.mapper;

import com.vidzai.procurement.dto.GoodsReceiptItemResponse;
import com.vidzai.procurement.dto.GoodsReceiptResponse;
import com.vidzai.procurement.dto.POItemReceiptStatusResponse;
import com.vidzai.procurement.dto.POReceiptSummaryResponse;
import com.vidzai.procurement.entity.GoodsReceipt;
import com.vidzai.procurement.entity.GoodsReceiptItem;
import com.vidzai.procurement.entity.POItem;
import com.vidzai.procurement.entity.PurchaseOrder;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class GoodsReceiptMapper {

    public GoodsReceiptResponse toResponse(GoodsReceipt receipt) {
        return toResponse(receipt, Map.of());
    }

    public GoodsReceiptResponse toResponse(GoodsReceipt receipt, Map<Long, Integer> priorReceivedByPoItemId) {
        PurchaseOrder po = receipt.getPurchaseOrder();
        List<GoodsReceiptItemResponse> itemResponses = receipt.getItems().stream()
                .map(item -> toItemResponse(item, priorReceivedByPoItemId))
                .toList();

        BigDecimal totalReceivedValue = itemResponses.stream()
                .map(GoodsReceiptItemResponse::receivedAmount)
                .reduce(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP), BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);

        return new GoodsReceiptResponse(
                receipt.getId(),
                receipt.getReceiptNumber(),
                po.getId(),
                po.getPoNumber(),
                po.getStatus(),
                po.getVersion(),
                po.getSupplier().getId(),
                po.getSupplier().getName(),
                receipt.getReceivedBy().getUsername(),
                receipt.getReceivedAt(),
                receipt.getDeliveryNoteRef(),
                receipt.getStatus(),
                receipt.getInspectionNotes(),
                totalReceivedValue,
                itemResponses,
                receipt.getCreatedAt()
        );
    }

    public GoodsReceiptItemResponse toItemResponse(
            GoodsReceiptItem item,
            Map<Long, Integer> priorReceivedByPoItemId
    ) {
        POItem poItem = item.getPoItem();
        int newlyReceived = item.getQuantityReceived();
        int ordered = poItem.getQuantityOrdered();
        int previouslyReceived = priorReceivedByPoItemId.containsKey(poItem.getId())
                ? priorReceivedByPoItemId.get(poItem.getId())
                : Math.max(0, poItem.getQuantityReceived() - newlyReceived);
        int cumulativeReceived = Math.min(ordered, previouslyReceived + newlyReceived);
        int remaining = Math.max(0, ordered - cumulativeReceived);

        BigDecimal unitPrice = poItem.getUnitPrice().setScale(2, RoundingMode.HALF_UP);
        BigDecimal receivedAmount = unitPrice
                .multiply(BigDecimal.valueOf(newlyReceived))
                .setScale(2, RoundingMode.HALF_UP);

        return new GoodsReceiptItemResponse(
                item.getId(),
                poItem.getId(),
                poItem.getLineNumber(),
                poItem.getItemName(),
                poItem.getUnitOfMeasure(),
                unitPrice,
                receivedAmount,
                ordered,
                previouslyReceived,
                newlyReceived,
                item.getQuantityAccepted(),
                item.getQuantityRejected(),
                cumulativeReceived,
                remaining,
                item.getRemarks()
        );
    }

    public POReceiptSummaryResponse toPoSummaryResponse(PurchaseOrder po, List<GoodsReceiptResponse> receiptResponses) {
        List<POItemReceiptStatusResponse> itemStatuses = po.getItems().stream()
                .map(this::toPoItemStatus)
                .toList();

        int totalOrdered = itemStatuses.stream().mapToInt(POItemReceiptStatusResponse::quantityOrdered).sum();
        int totalReceived = itemStatuses.stream().mapToInt(POItemReceiptStatusResponse::quantityReceived).sum();
        int totalRemaining = itemStatuses.stream().mapToInt(POItemReceiptStatusResponse::quantityRemaining).sum();

        BigDecimal totalReceivedValue = itemStatuses.stream()
                .map(POItemReceiptStatusResponse::receivedValue)
                .reduce(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP), BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);

        BigDecimal totalOrderAmount = po.getTotalAmount().setScale(2, RoundingMode.HALF_UP);
        BigDecimal outstandingValue = totalOrderAmount.subtract(totalReceivedValue)
                .max(BigDecimal.ZERO)
                .setScale(2, RoundingMode.HALF_UP);

        BigDecimal fulfillmentPct = totalOrdered > 0
                ? BigDecimal.valueOf(totalReceived)
                        .multiply(new BigDecimal("100.00"))
                        .divide(BigDecimal.valueOf(totalOrdered), 2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        return new POReceiptSummaryResponse(
                po.getId(),
                po.getPoNumber(),
                po.getStatus(),
                po.getVersion(),
                po.getSupplier().getName(),
                po.getCurrency(),
                totalOrderAmount,
                totalReceivedValue,
                outstandingValue,
                totalOrdered,
                totalReceived,
                totalRemaining,
                fulfillmentPct,
                itemStatuses,
                receiptResponses
        );
    }

    private POItemReceiptStatusResponse toPoItemStatus(POItem item) {
        int ordered = item.getQuantityOrdered();
        int received = item.getQuantityReceived();
        int remaining = Math.max(0, ordered - received);
        BigDecimal unitPrice = item.getUnitPrice().setScale(2, RoundingMode.HALF_UP);
        BigDecimal lineTotal = item.getLineTotal().setScale(2, RoundingMode.HALF_UP);
        BigDecimal receivedValue = unitPrice.multiply(BigDecimal.valueOf(received)).setScale(2, RoundingMode.HALF_UP);
        BigDecimal remainingValue = lineTotal.subtract(receivedValue).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);

        return new POItemReceiptStatusResponse(
                item.getId(),
                item.getLineNumber(),
                item.getItemName(),
                item.getUnitOfMeasure(),
                unitPrice,
                ordered,
                received,
                remaining,
                lineTotal,
                receivedValue,
                remainingValue
        );
    }
}
