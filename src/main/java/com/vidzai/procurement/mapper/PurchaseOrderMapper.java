package com.vidzai.procurement.mapper;

import com.vidzai.procurement.dto.AuditLogResponse;
import com.vidzai.procurement.dto.POItemResponse;
import com.vidzai.procurement.dto.PurchaseOrderResponse;
import com.vidzai.procurement.entity.AuditLog;
import com.vidzai.procurement.entity.POItem;
import com.vidzai.procurement.entity.PurchaseOrder;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class PurchaseOrderMapper {

    public PurchaseOrderResponse toResponse(PurchaseOrder po) {
        List<POItemResponse> items = po.getItems().stream()
                .map(this::toItemResponse)
                .toList();

        int totalOrdered = po.getItems().stream().mapToInt(POItem::getQuantityOrdered).sum();
        int totalReceived = po.getItems().stream().mapToInt(POItem::getQuantityReceived).sum();
        BigDecimal fulfillmentPct = totalOrdered > 0
                ? BigDecimal.valueOf(totalReceived)
                        .multiply(new BigDecimal("100.00"))
                        .divide(BigDecimal.valueOf(totalOrdered), 2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        return new PurchaseOrderResponse(
                po.getId(),
                po.getPoNumber(),
                po.getRequisition() != null ? po.getRequisition().getId() : null,
                po.getRequisition() != null ? po.getRequisition().getRequisitionNumber() : null,
                po.getSupplier().getId(),
                po.getSupplier().getSupplierCode(),
                po.getSupplier().getName(),
                po.getDepartment().getId(),
                po.getDepartment().getName(),
                po.getBuyer().getUsername(),
                po.getStatus(),
                po.getTotalAmount(),
                po.getCurrency(),
                po.getPaymentTerms(),
                po.getShippingAddress(),
                po.getExpectedDeliveryDate(),
                po.getIssuedAt(),
                po.getAcknowledgedAt(),
                po.getClosedAt(),
                po.getCancellationReason(),
                po.getVersion(),
                fulfillmentPct,
                items,
                po.getCreatedAt(),
                po.getUpdatedAt()
        );
    }

    public POItemResponse toItemResponse(POItem item) {
        int pending = Math.max(0, item.getQuantityOrdered() - item.getQuantityReceived());
        return new POItemResponse(
                item.getId(),
                item.getRequisitionItem() != null ? item.getRequisitionItem().getId() : null,
                item.getLineNumber(),
                item.getItemName(),
                item.getDescription(),
                item.getQuantityOrdered(),
                item.getQuantityReceived(),
                pending,
                item.getUnitOfMeasure(),
                item.getUnitPrice(),
                item.getLineTotal()
        );
    }

    public AuditLogResponse toAuditLogResponse(AuditLog log) {
        return new AuditLogResponse(
                log.getId(),
                log.getEntityType(),
                log.getEntityId(),
                log.getAction(),
                log.getActorUsername(),
                log.getIpAddress(),
                log.getDetails(),
                log.getCreatedAt()
        );
    }
}
