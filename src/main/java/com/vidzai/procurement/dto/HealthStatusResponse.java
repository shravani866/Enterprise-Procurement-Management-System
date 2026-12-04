package com.vidzai.procurement.dto;

import java.time.Instant;
import java.util.Map;

public record HealthStatusResponse(
        String status,
        String application,
        String databaseProduct,
        Instant timestamp,
        Map<String, Long> seededCounts
) {
}
