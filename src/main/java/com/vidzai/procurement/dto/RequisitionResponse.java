package com.vidzai.procurement.dto;

import com.vidzai.procurement.entity.enums.RequisitionStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record RequisitionResponse(
        Long id,
        String requisitionNumber,
        String title,
        String description,
        String requesterUsername,
        String requesterFullName,
        Long departmentId,
        String departmentName,
        Long categoryId,
        String categoryName,
        Long preferredSupplierId,
        String preferredSupplierName,
        RequisitionStatus status,
        BigDecimal totalAmount,
        String currency,
        LocalDate neededByDate,
        Instant submittedAt,
        Instant approvedAt,
        String rejectionReason,
        Long version,
        List<RequisitionItemResponse> items,
        List<ApprovalStepResponse> approvalSteps,
        Instant createdAt,
        Instant updatedAt
) {
}
