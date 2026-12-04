package com.vidzai.procurement.dto;

import java.time.Instant;

public record CategoryResponse(
        Long id,
        String code,
        String name,
        String description,
        Long parentCategoryId,
        String parentCategoryName,
        boolean active,
        Instant createdAt
) {
}
