package com.vidzai.procurement.dto;

import com.vidzai.procurement.entity.enums.AuditAction;
import java.time.Instant;

public record AuditLogResponse(
        Long id,
        String entityType,
        Long entityId,
        AuditAction action,
        String actorUsername,
        String ipAddress,
        String details,
        Instant createdAt
) {
    public AuditLogResponse(
            Long id,
            String entityType,
            Long entityId,
            AuditAction action,
            String actorUsername,
            String details,
            Instant createdAt
    ) {
        this(id, entityType, entityId, action, actorUsername, null, details, createdAt);
    }
}
