package com.vidzai.procurement.dto;

import jakarta.validation.constraints.Size;

public record ApprovalActionRequest(
        @Size(max = 1000, message = "Comments must not exceed 1000 characters")
        String comments
) {
}
