package com.vidzai.procurement.service;

import com.vidzai.procurement.dto.ComplianceDocRequest;
import com.vidzai.procurement.dto.SupplierRatingRequest;
import com.vidzai.procurement.dto.SupplierRequest;
import com.vidzai.procurement.dto.SupplierResponse;
import com.vidzai.procurement.dto.SupplierStatusActionRequest;
import com.vidzai.procurement.entity.Supplier;
import com.vidzai.procurement.entity.SupplierComplianceDoc;
import com.vidzai.procurement.entity.User;
import com.vidzai.procurement.entity.enums.AuditAction;
import com.vidzai.procurement.entity.enums.SupplierStatus;
import com.vidzai.procurement.exception.BusinessRuleException;
import com.vidzai.procurement.exception.ResourceNotFoundException;
import com.vidzai.procurement.mapper.SupplierMapper;
import com.vidzai.procurement.repository.SupplierComplianceDocRepository;
import com.vidzai.procurement.repository.SupplierRepository;
import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages supplier registration, GST/Tax ID validation, compliance verification,
 * lifecycle status transitions (activation, suspension, blacklisting), and performance ratings.
 */
@Service
public class SupplierService {

    private static final Map<SupplierStatus, Set<SupplierStatus>> ALLOWED_STATUS_TRANSITIONS =
            buildAllowedTransitions();

    private final SupplierRepository supplierRepository;
    private final SupplierComplianceDocRepository complianceDocRepository;
    private final SupplierMapper supplierMapper;
    private final AuditLogService auditLogService;
    private final CurrentUserService currentUserService;

    public SupplierService(
            SupplierRepository supplierRepository,
            SupplierComplianceDocRepository complianceDocRepository,
            SupplierMapper supplierMapper,
            AuditLogService auditLogService,
            CurrentUserService currentUserService
    ) {
        this.supplierRepository = supplierRepository;
        this.complianceDocRepository = complianceDocRepository;
        this.supplierMapper = supplierMapper;
        this.auditLogService = auditLogService;
        this.currentUserService = currentUserService;
    }

    private static Map<SupplierStatus, Set<SupplierStatus>> buildAllowedTransitions() {
        EnumMap<SupplierStatus, Set<SupplierStatus>> map = new EnumMap<>(SupplierStatus.class);
        map.put(SupplierStatus.PENDING_VALIDATION, EnumSet.of(
                SupplierStatus.ACTIVE, SupplierStatus.REJECTED, SupplierStatus.BLACKLISTED));
        map.put(SupplierStatus.ACTIVE, EnumSet.of(
                SupplierStatus.SUSPENDED, SupplierStatus.BLACKLISTED));
        map.put(SupplierStatus.SUSPENDED, EnumSet.of(
                SupplierStatus.ACTIVE, SupplierStatus.BLACKLISTED));
        map.put(SupplierStatus.REJECTED, EnumSet.of(
                SupplierStatus.PENDING_VALIDATION, SupplierStatus.BLACKLISTED));
        map.put(SupplierStatus.BLACKLISTED, EnumSet.noneOf(SupplierStatus.class));
        return Map.copyOf(map);
    }

    /**
     * Lists suppliers optionally filtered by status.
     *
     * @param status optional supplier lifecycle status
     * @return list of {@link SupplierResponse}
     */
    @Transactional(readOnly = true)
    public List<SupplierResponse> listSuppliers(SupplierStatus status) {
        List<Supplier> suppliers = status == null
                ? supplierRepository.findAllByOrderByNameAsc()
                : supplierRepository.findByStatusOrderByNameAsc(status);
        return suppliers.stream().map(supplierMapper::toResponse).toList();
    }

    /**
     * Fetches a single supplier profile including compliance documents.
     *
     * @param id supplier primary key
     * @return {@link SupplierResponse}
     */
    @Transactional(readOnly = true)
    public SupplierResponse getSupplier(Long id) {
        Supplier supplier = findSupplierOrThrow(id);
        return supplierMapper.toResponse(supplier);
    }

    /**
     * Registers a new supplier in {@code PENDING_VALIDATION} status after duplicate checks.
     *
     * @param request       validated supplier payload
     * @param actorUsername acting username (nullable)
     * @return created {@link SupplierResponse}
     */
    @Transactional
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPPLIER_MANAGER')")
    public SupplierResponse registerSupplier(SupplierRequest request, String actorUsername) {
        String code = request.supplierCode().trim().toUpperCase();
        String taxId = request.taxId().trim().toUpperCase();

        if (supplierRepository.existsBySupplierCode(code)) {
            throw new BusinessRuleException("Supplier code already exists: " + code);
        }
        if (supplierRepository.existsByTaxId(taxId)) {
            throw new BusinessRuleException("Supplier with Tax ID / GSTIN already exists: " + taxId);
        }

        Supplier supplier = new Supplier();
        supplierMapper.updateEntityFromRequest(supplier, request);
        supplier.setStatus(SupplierStatus.PENDING_VALIDATION);
        supplier.setRating(BigDecimal.ZERO);
        supplier.setOnTimeDeliveryRate(new BigDecimal("100.00"));
        supplier.setComplianceVerified(false);
        supplier.setStatusReason("Registered; awaiting compliance validation");

        Supplier saved = supplierRepository.save(supplier);
        User actor = currentUserService.resolveActor(actorUsername, "supplier.mgr");
        auditLogService.record("SUPPLIER", saved.getId(), AuditAction.CREATE, actor,
                "Registered supplier " + saved.getSupplierCode() + " (" + saved.getTaxId() + ")");
        return supplierMapper.toResponse(saved);
    }

    /**
     * Updates an existing supplier profile while preserving uniqueness constraints.
     *
     * @param id            supplier primary key
     * @param request       updated supplier payload
     * @param actorUsername acting username (nullable)
     * @return updated {@link SupplierResponse}
     */
    @Transactional
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPPLIER_MANAGER')")
    public SupplierResponse updateSupplier(Long id, SupplierRequest request, String actorUsername) {
        Supplier supplier = findSupplierOrThrow(id);
        String code = request.supplierCode().trim().toUpperCase();
        String taxId = request.taxId().trim().toUpperCase();

        if (!supplier.getSupplierCode().equals(code) && supplierRepository.existsBySupplierCode(code)) {
            throw new BusinessRuleException("Supplier code already exists: " + code);
        }
        if (!supplier.getTaxId().equals(taxId) && supplierRepository.existsByTaxId(taxId)) {
            throw new BusinessRuleException("Supplier with Tax ID / GSTIN already exists: " + taxId);
        }

        supplierMapper.updateEntityFromRequest(supplier, request);
        Supplier saved = supplierRepository.save(supplier);
        User actor = currentUserService.resolveActor(actorUsername, "supplier.mgr");
        auditLogService.record("SUPPLIER", saved.getId(), AuditAction.UPDATE, actor,
                "Updated supplier profile " + saved.getSupplierCode());
        return supplierMapper.toResponse(saved);
    }

    /**
     * Transitions a supplier status (activation, rejection, suspension, blacklisting).
     * Activation requires verified compliance status.
     *
     * @param id            supplier primary key
     * @param request       target status and optional reason
     * @param actorUsername acting username (nullable)
     * @return updated {@link SupplierResponse}
     */
    @Transactional
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPPLIER_MANAGER')")
    public SupplierResponse changeStatus(Long id, SupplierStatusActionRequest request, String actorUsername) {
        Supplier supplier = findSupplierOrThrow(id);
        SupplierStatus current = supplier.getStatus();
        SupplierStatus target = request.targetStatus();

        if (current == target) {
            throw new BusinessRuleException("Supplier is already in status " + target);
        }
        Set<SupplierStatus> allowed = ALLOWED_STATUS_TRANSITIONS.getOrDefault(current, Set.of());
        if (!allowed.contains(target)) {
            throw new BusinessRuleException(
                    "Cannot transition supplier from " + current + " to " + target);
        }
        if (target == SupplierStatus.ACTIVE && !supplier.isComplianceVerified()) {
            boolean hasVerifiedDoc = supplier.getComplianceDocs().stream().anyMatch(SupplierComplianceDoc::isVerified);
            if (!hasVerifiedDoc) {
                throw new BusinessRuleException(
                        "Supplier cannot be activated until at least one compliance document is verified");
            }
            supplier.setComplianceVerified(true);
        }
        if ((target == SupplierStatus.BLACKLISTED || target == SupplierStatus.SUSPENDED
                || target == SupplierStatus.REJECTED)
                && (request.reason() == null || request.reason().isBlank())) {
            throw new BusinessRuleException("A reason is required when setting supplier status to " + target);
        }

        supplier.setStatus(target);
        supplier.setStatusReason(request.reason());
        Supplier saved = supplierRepository.save(supplier);

        User actor = currentUserService.resolveActor(actorUsername, "supplier.mgr");
        auditLogService.record("SUPPLIER", saved.getId(), AuditAction.STATUS_CHANGE, actor,
                "Status changed from " + current + " to " + target
                        + (request.reason() != null ? " — " + request.reason() : ""));
        return supplierMapper.toResponse(saved);
    }

    /**
     * Updates a supplier's performance rating and on-time delivery percentage.
     *
     * @param id            supplier primary key
     * @param request       validated performance metrics
     * @param actorUsername acting username (nullable)
     * @return updated {@link SupplierResponse}
     */
    @Transactional
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPPLIER_MANAGER')")
    public SupplierResponse updatePerformanceRating(Long id, SupplierRatingRequest request, String actorUsername) {
        Supplier supplier = findSupplierOrThrow(id);
        supplier.setRating(request.rating());
        supplier.setOnTimeDeliveryRate(request.onTimeDeliveryRate());
        Supplier saved = supplierRepository.save(supplier);

        User actor = currentUserService.resolveActor(actorUsername, "supplier.mgr");
        auditLogService.record("SUPPLIER", saved.getId(), AuditAction.UPDATE, actor,
                "Updated rating=" + request.rating() + ", OTD=" + request.onTimeDeliveryRate() + "%");
        return supplierMapper.toResponse(saved);
    }

    /**
     * Attaches a compliance document to a supplier and optionally marks compliance verified.
     *
     * @param supplierId    supplier primary key
     * @param request       compliance document payload
     * @param actorUsername acting username (nullable)
     * @return updated {@link SupplierResponse}
     */
    @Transactional
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPPLIER_MANAGER')")
    public SupplierResponse addComplianceDocument(
            Long supplierId,
            ComplianceDocRequest request,
            String actorUsername
    ) {
        Supplier supplier = findSupplierOrThrow(supplierId);
        User actor = currentUserService.resolveActor(actorUsername, "supplier.mgr");

        SupplierComplianceDoc doc = new SupplierComplianceDoc();
        doc.setSupplier(supplier);
        doc.setDocType(request.docType().trim().toUpperCase());
        doc.setDocNumber(request.docNumber().trim());
        doc.setDocumentUrl(request.documentUrl());
        doc.setIssuedAt(request.issuedAt());
        doc.setExpiresAt(request.expiresAt());
        doc.setVerified(request.verified());
        if (request.verified()) {
            doc.setVerifiedBy(actor);
            supplier.setComplianceVerified(true);
        }
        doc.setNotes(request.notes());

        complianceDocRepository.save(doc);
        supplier.getComplianceDocs().add(doc);
        Supplier saved = supplierRepository.save(supplier);

        auditLogService.record("SUPPLIER", saved.getId(), AuditAction.UPDATE, actor,
                "Added compliance doc " + doc.getDocType() + " #" + doc.getDocNumber()
                        + (doc.isVerified() ? " (verified)" : ""));
        return supplierMapper.toResponse(saved);
    }

    /**
     * Marks an existing compliance document as verified and updates supplier compliance flag.
     *
     * @param supplierId    supplier primary key
     * @param docId         compliance document primary key
     * @param actorUsername acting username (nullable)
     * @return updated {@link SupplierResponse}
     */
    @Transactional
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPPLIER_MANAGER')")
    public SupplierResponse verifyComplianceDocument(Long supplierId, Long docId, String actorUsername) {
        Supplier supplier = findSupplierOrThrow(supplierId);
        SupplierComplianceDoc doc = complianceDocRepository.findById(docId)
                .filter(d -> d.getSupplier().getId().equals(supplierId))
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Compliance document not found: " + docId + " for supplier " + supplierId));

        User actor = currentUserService.resolveActor(actorUsername, "supplier.mgr");
        doc.setVerified(true);
        doc.setVerifiedBy(actor);
        complianceDocRepository.save(doc);

        supplier.setComplianceVerified(true);
        Supplier saved = supplierRepository.save(supplier);

        auditLogService.record("SUPPLIER", saved.getId(), AuditAction.UPDATE, actor,
                "Verified compliance doc #" + doc.getDocNumber());
        return supplierMapper.toResponse(saved);
    }

    private Supplier findSupplierOrThrow(Long id) {
        return supplierRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Supplier not found with id: " + id));
    }
}
