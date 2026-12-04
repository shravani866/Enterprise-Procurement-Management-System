package com.vidzai.procurement.dto;

import com.vidzai.procurement.entity.enums.ApprovalStepStatus;
import com.vidzai.procurement.entity.enums.RoleName;
import java.time.Instant;

public record ApprovalStepResponse(
        Long id,
        Integer levelOrder,
        RoleName requiredRole,
        String assignedApproverUsername,
        String delegatedFromUsername,
        String actedByUsername,
        ApprovalStepStatus status,
        String comments,
        Instant dueAt,
        Instant actedAt
) {
}
