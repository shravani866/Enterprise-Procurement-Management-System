package com.vidzai.procurement.dto;

import java.util.List;

public record UserSummaryResponse(
        Long id,
        String username,
        String email,
        String fullName,
        Long departmentId,
        String departmentName,
        boolean active,
        List<String> roles
) {
}
