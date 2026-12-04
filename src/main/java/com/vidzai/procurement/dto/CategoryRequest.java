package com.vidzai.procurement.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CategoryRequest(
        @NotBlank(message = "Category code is required")
        @Size(max = 30)
        String code,

        @NotBlank(message = "Category name is required")
        @Size(max = 120)
        String name,

        @Size(max = 500)
        String description,

        Long parentCategoryId,
        boolean active
) {
}
