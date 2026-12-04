package com.vidzai.procurement.service;

import com.vidzai.procurement.dto.AuditLogPageResponse;
import com.vidzai.procurement.dto.AuditLogResponse;
import com.vidzai.procurement.entity.AuditLog;
import com.vidzai.procurement.entity.User;
import com.vidzai.procurement.entity.enums.AuditAction;
import com.vidzai.procurement.exception.BusinessRuleException;
import com.vidzai.procurement.exception.ResourceNotFoundException;
import com.vidzai.procurement.repository.AuditLogRepository;
import jakarta.persistence.criteria.Predicate;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Persists and queries structured audit log records for procurement operations,
 * security events, and workflow state transitions.
 */
@Service
public class AuditLogService {

    private static final int DEFAULT_PAGE_SIZE = 25;
    private static final int MAX_PAGE_SIZE = 200;
    private static final int MAX_IP_LENGTH = 45;

    private final AuditLogRepository auditLogRepository;

    public AuditLogService(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    /**
     * Records an audit entry for an entity action, resolving client IP from the active HTTP request if present.
     */
    @Transactional
    public void record(String entityType, Long entityId, AuditAction action, User actor, String details) {
        record(entityType, entityId, action, actor, resolveCurrentRequestIp(), details);
    }

    /**
     * Records an audit entry with an explicit IP address override.
     */
    @Transactional
    public void record(
            String entityType,
            Long entityId,
            AuditAction action,
            User actor,
            String ipAddress,
            String details
    ) {
        AuditLog log = new AuditLog();
        log.setEntityType(entityType);
        log.setEntityId(entityId);
        log.setAction(action);
        log.setActor(actor);
        log.setActorUsername(actor != null ? actor.getUsername() : "SYSTEM");
        log.setIpAddress(sanitizeIp(ipAddress));
        log.setDetails(details);
        auditLogRepository.save(log);
    }

    /**
     * Searches audit logs with optional filtering by entity type, action, actor, date range, and free-text query.
     */
    @Transactional(readOnly = true)
    @PreAuthorize("hasAnyRole('ADMIN', 'AUDITOR')")
    public AuditLogPageResponse searchAuditLogs(
            String entityType,
            AuditAction action,
            String actorUsername,
            LocalDate startDate,
            LocalDate endDate,
            String query,
            int page,
            int size
    ) {
        if (startDate != null && endDate != null && startDate.isAfter(endDate)) {
            throw new BusinessRuleException("startDate cannot be after endDate");
        }

        int safePage = Math.max(0, page);
        int safeSize = size <= 0 ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);
        Pageable pageable = PageRequest.of(
                safePage,
                safeSize,
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))
        );

        Specification<AuditLog> spec = buildSpecification(entityType, action, actorUsername, startDate, endDate, query);
        Page<AuditLog> result = auditLogRepository.findAll(spec, pageable);

        List<AuditLogResponse> content = result.getContent().stream()
                .map(this::toResponse)
                .toList();

        return new AuditLogPageResponse(
                content,
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages()
        );
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAnyRole('ADMIN', 'AUDITOR')")
    public AuditLogResponse getAuditLog(Long id) {
        AuditLog log = auditLogRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Audit log not found with id: " + id));
        return toResponse(log);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAnyRole('ADMIN', 'AUDITOR')")
    public List<String> listDistinctEntityTypes() {
        return auditLogRepository.findDistinctEntityTypes();
    }

    private Specification<AuditLog> buildSpecification(
            String entityType,
            AuditAction action,
            String actorUsername,
            LocalDate startDate,
            LocalDate endDate,
            String query
    ) {
        return (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (entityType != null && !entityType.isBlank()) {
                predicates.add(cb.equal(cb.upper(root.get("entityType")), entityType.trim().toUpperCase(Locale.ROOT)));
            }
            if (action != null) {
                predicates.add(cb.equal(root.get("action"), action));
            }
            if (actorUsername != null && !actorUsername.isBlank()) {
                predicates.add(cb.like(
                        cb.lower(root.get("actorUsername")),
                        "%" + actorUsername.trim().toLowerCase(Locale.ROOT) + "%"
                ));
            }
            if (startDate != null) {
                Instant from = startDate.atStartOfDay(ZoneOffset.UTC).toInstant();
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from));
            }
            if (endDate != null) {
                Instant toExclusive = endDate.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
                predicates.add(cb.lessThan(root.get("createdAt"), toExclusive));
            }
            if (query != null && !query.isBlank()) {
                String pattern = "%" + query.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("details")), pattern),
                        cb.like(cb.lower(root.get("actorUsername")), pattern),
                        cb.like(cb.lower(root.get("entityType")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("ipAddress"), "")), pattern)
                ));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private AuditLogResponse toResponse(AuditLog log) {
        return new AuditLogResponse(
                log.getId(),
                log.getEntityType(),
                log.getEntityId(),
                log.getAction(),
                log.getActorUsername(),
                log.getIpAddress(),
                log.getDetails(),
                log.getCreatedAt()
        );
    }

    private String resolveCurrentRequestIp() {
        RequestAttributes attrs = RequestContextHolder.getRequestAttributes();
        if (!(attrs instanceof ServletRequestAttributes servletAttrs)) {
            return null;
        }
        HttpServletRequest request = servletAttrs.getRequest();
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            String first = forwarded.split(",")[0].trim();
            if (!first.isBlank()) {
                return first;
            }
        }
        String realIp = request.getHeader("X-Real-IP");
        if (realIp != null && !realIp.isBlank()) {
            return realIp.trim();
        }
        return request.getRemoteAddr();
    }

    private String sanitizeIp(String ipAddress) {
        if (ipAddress == null || ipAddress.isBlank()) {
            return null;
        }
        String trimmed = ipAddress.trim();
        return trimmed.length() > MAX_IP_LENGTH ? trimmed.substring(0, MAX_IP_LENGTH) : trimmed;
    }
}
