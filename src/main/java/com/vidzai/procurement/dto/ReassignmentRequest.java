package com.vidzai.procurement.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ReassignmentRequest(
        @NotNull(message = "Target approver ID is required")
        Long targetApproverId,

        @Size(max = 500, message = "Reason must not exceed 500 characters")
        String reason
) {
}
