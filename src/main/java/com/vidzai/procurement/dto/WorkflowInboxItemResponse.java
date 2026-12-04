package com.vidzai.procurement.dto;

import com.vidzai.procurement.entity.enums.ApprovalStepStatus;
import com.vidzai.procurement.entity.enums.RequisitionStatus;
import com.vidzai.procurement.entity.enums.RoleName;
import java.math.BigDecimal;
import java.time.Instant;

public record WorkflowInboxItemResponse(
        Long stepId,
        Long requisitionId,
        String requisitionNumber,
        String title,
        String requesterUsername,
        String departmentName,
        BigDecimal totalAmount,
        String currency,
        Integer levelOrder,
        RoleName requiredRole,
        String assignedApproverUsername,
        ApprovalStepStatus stepStatus,
        RequisitionStatus requisitionStatus,
        Instant dueAt
) {
}
