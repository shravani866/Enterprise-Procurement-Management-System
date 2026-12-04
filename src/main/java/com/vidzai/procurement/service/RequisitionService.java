package com.vidzai.procurement.service;

import com.vidzai.procurement.dto.RequisitionItemRequest;
import com.vidzai.procurement.dto.RequisitionRequest;
import com.vidzai.procurement.dto.RequisitionResponse;
import com.vidzai.procurement.entity.ApprovalStep;
import com.vidzai.procurement.entity.Department;
import com.vidzai.procurement.entity.ProcurementCategory;
import com.vidzai.procurement.entity.PurchaseRequisition;
import com.vidzai.procurement.entity.RequisitionItem;
import com.vidzai.procurement.entity.Supplier;
import com.vidzai.procurement.entity.User;
import com.vidzai.procurement.entity.enums.ApprovalStepStatus;
import com.vidzai.procurement.entity.enums.AuditAction;
import com.vidzai.procurement.entity.enums.RequisitionStatus;
import com.vidzai.procurement.entity.enums.RoleName;
import com.vidzai.procurement.entity.enums.SupplierStatus;
import com.vidzai.procurement.exception.BusinessRuleException;
import com.vidzai.procurement.exception.ResourceNotFoundException;
import com.vidzai.procurement.mapper.RequisitionMapper;
import com.vidzai.procurement.repository.DepartmentRepository;
import com.vidzai.procurement.repository.ProcurementCategoryRepository;
import com.vidzai.procurement.repository.PurchaseRequisitionRepository;
import com.vidzai.procurement.repository.SupplierRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.Year;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages purchase requisition lifecycle operations: draft creation, editing,
 * line-item BigDecimal calculation, category/supplier/budget validation,
 * submission, and cancellation.
 */
@Service
public class RequisitionService {

    private static final Set<RequisitionStatus> EDITABLE_STATUSES = EnumSet.of(
            RequisitionStatus.DRAFT,
            RequisitionStatus.RETURNED_FOR_CHANGES
    );

    private static final Set<RequisitionStatus> CANCELLABLE_STATUSES = EnumSet.of(
            RequisitionStatus.DRAFT,
            RequisitionStatus.SUBMITTED,
            RequisitionStatus.PENDING_APPROVAL,
            RequisitionStatus.RETURNED_FOR_CHANGES,
            RequisitionStatus.ESCALATED
    );

    private static final Set<ApprovalStepStatus> OPEN_STEP_STATUSES = EnumSet.of(
            ApprovalStepStatus.PENDING,
            ApprovalStepStatus.ESCALATED,
            ApprovalStepStatus.REASSIGNED
    );

    private final PurchaseRequisitionRepository requisitionRepository;
    private final DepartmentRepository departmentRepository;
    private final ProcurementCategoryRepository categoryRepository;
    private final SupplierRepository supplierRepository;
    private final RequisitionMapper requisitionMapper;
    private final AuditLogService auditLogService;
    private final CurrentUserService currentUserService;

    public RequisitionService(
            PurchaseRequisitionRepository requisitionRepository,
            DepartmentRepository departmentRepository,
            ProcurementCategoryRepository categoryRepository,
            SupplierRepository supplierRepository,
            RequisitionMapper requisitionMapper,
            AuditLogService auditLogService,
            CurrentUserService currentUserService
    ) {
        this.requisitionRepository = requisitionRepository;
        this.departmentRepository = departmentRepository;
        this.categoryRepository = categoryRepository;
        this.supplierRepository = supplierRepository;
        this.requisitionMapper = requisitionMapper;
        this.auditLogService = auditLogService;
        this.currentUserService = currentUserService;
    }

    /**
     * Lists all purchase requisitions ordered newest first.
     *
     * @return list of {@link RequisitionResponse}
     */
    @Transactional(readOnly = true)
    public List<RequisitionResponse> listAll() {
        return requisitionRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(requisitionMapper::toResponse)
                .toList();
    }

    /**
     * Lists requisitions created by the resolved user ("My Requests").
     *
     * @param actorUsername optional username override
     * @return list of {@link RequisitionResponse}
     */
    @Transactional(readOnly = true)
    public List<RequisitionResponse> listMyRequisitions(String actorUsername) {
        User requester = currentUserService.resolveActor(actorUsername, "requester.it");
        return requisitionRepository.findByRequester_UsernameOrderByCreatedAtDesc(requester.getUsername())
                .stream()
                .map(requisitionMapper::toResponse)
                .toList();
    }

    /**
     * Retrieves a single requisition with its line items and approval steps.
     *
     * @param id requisition primary key
     * @return {@link RequisitionResponse}
     */
    @Transactional(readOnly = true)
    public RequisitionResponse getRequisition(Long id) {
        return requisitionMapper.toResponse(findRequisitionOrThrow(id));
    }

    /**
     * Creates a new purchase requisition in {@code DRAFT} status after validating
     * active department, active category, active suppliers, line items, and budget.
     *
     * @param request       validated requisition request
     * @param actorUsername optional requester username
     * @return created {@link RequisitionResponse}
     */
    @Transactional
    @PreAuthorize("hasAnyRole('ADMIN', 'REQUESTER', 'APPROVER', 'PROCUREMENT_MANAGER')")
    public RequisitionResponse createDraft(RequisitionRequest request, String actorUsername) {
        User requester = currentUserService.resolveActor(actorUsername, "requester.it");

        PurchaseRequisition requisition = new PurchaseRequisition();
        requisition.setRequisitionNumber(generateRequisitionNumber());
        requisition.setRequester(requester);
        requisition.setStatus(RequisitionStatus.DRAFT);

        applyAndValidateRequisition(requisition, request, null);

        PurchaseRequisition saved = requisitionRepository.save(requisition);
        auditLogService.record("PURCHASE_REQUISITION", saved.getId(), AuditAction.CREATE, requester,
                "Created draft requisition " + saved.getRequisitionNumber() + " total=" + saved.getTotalAmount());
        return requisitionMapper.toResponse(saved);
    }

    /**
     * Updates an existing requisition while in {@code DRAFT} or {@code RETURNED_FOR_CHANGES} status.
     *
     * @param id            requisition primary key
     * @param request       updated requisition payload
     * @param actorUsername optional acting username
     * @return updated {@link RequisitionResponse}
     */
    @Transactional
    @PreAuthorize("hasAnyRole('ADMIN', 'REQUESTER', 'APPROVER', 'PROCUREMENT_MANAGER')")
    public RequisitionResponse updateRequisition(Long id, RequisitionRequest request, String actorUsername) {
        PurchaseRequisition requisition = findRequisitionOrThrow(id);
        User actor = currentUserService.resolveActor(actorUsername, requisition.getRequester().getUsername());
        enforceRequesterOrManager(requisition, actor);
        if (!EDITABLE_STATUSES.contains(requisition.getStatus())) {
            throw new BusinessRuleException(
                    "Requisition in status " + requisition.getStatus() + " cannot be edited");
        }

        applyAndValidateRequisition(requisition, request, requisition.getId());

        PurchaseRequisition saved = requisitionRepository.save(requisition);
        auditLogService.record("PURCHASE_REQUISITION", saved.getId(), AuditAction.UPDATE, actor,
                "Updated requisition " + saved.getRequisitionNumber() + " total=" + saved.getTotalAmount());
        return requisitionMapper.toResponse(saved);
    }

    /**
     * Submits a {@code DRAFT} or {@code RETURNED_FOR_CHANGES} requisition after re-validating
     * category, supplier status, and department budget availability.
     *
     * @param id            requisition primary key
     * @param actorUsername optional acting username
     * @return submitted {@link RequisitionResponse}
     */
    @Transactional
    @PreAuthorize("hasAnyRole('ADMIN', 'REQUESTER', 'APPROVER', 'PROCUREMENT_MANAGER')")
    public RequisitionResponse submitRequisition(Long id, String actorUsername) {
        PurchaseRequisition requisition = findRequisitionOrThrow(id);
        User actor = currentUserService.resolveActor(actorUsername, requisition.getRequester().getUsername());
        enforceRequesterOrManager(requisition, actor);
        if (!EDITABLE_STATUSES.contains(requisition.getStatus())) {
            throw new BusinessRuleException(
                    "Only DRAFT or RETURNED_FOR_CHANGES requisitions can be submitted; current status: "
                            + requisition.getStatus());
        }
        if (requisition.getItems().isEmpty()) {
            throw new BusinessRuleException("Cannot submit a requisition without line items");
        }

        validateDepartmentActive(requisition.getDepartment());
        validateCategoryActive(requisition.getCategory());
        if (requisition.getPreferredSupplier() != null) {
            validateSupplierActive(requisition.getPreferredSupplier());
        }
        for (RequisitionItem item : requisition.getItems()) {
            if (item.getSuggestedSupplier() != null) {
                validateSupplierActive(item.getSuggestedSupplier());
            }
        }
        validateDepartmentBudget(requisition.getDepartment(), requisition.getTotalAmount(), requisition.getId());

        requisition.setStatus(RequisitionStatus.SUBMITTED);
        requisition.setSubmittedAt(Instant.now());
        requisition.setRejectionReason(null);

        PurchaseRequisition saved = requisitionRepository.save(requisition);
        auditLogService.record("PURCHASE_REQUISITION", saved.getId(), AuditAction.SUBMIT, actor,
                "Submitted requisition " + saved.getRequisitionNumber() + " for approval");
        return requisitionMapper.toResponse(saved);
    }

    /**
     * Cancels a requisition that has not yet been finalized or converted to a PO.
     *
     * @param id            requisition primary key
     * @param reason        optional cancellation reason
     * @param actorUsername optional acting username
     * @return cancelled {@link RequisitionResponse}
     */
    @Transactional
    @PreAuthorize("hasAnyRole('ADMIN', 'REQUESTER', 'APPROVER', 'PROCUREMENT_MANAGER')")
    public RequisitionResponse cancelRequisition(Long id, String reason, String actorUsername) {
        PurchaseRequisition requisition = findRequisitionOrThrow(id);
        User actor = currentUserService.resolveActor(actorUsername, requisition.getRequester().getUsername());
        enforceRequesterOrManager(requisition, actor);
        if (!CANCELLABLE_STATUSES.contains(requisition.getStatus())) {
            throw new BusinessRuleException(
                    "Cannot cancel requisition in status " + requisition.getStatus());
        }

        requisition.setStatus(RequisitionStatus.CANCELLED);
        if (reason != null && !reason.isBlank()) {
            requisition.setRejectionReason(reason.trim());
        }

        for (ApprovalStep step : requisition.getApprovalSteps()) {
            if (OPEN_STEP_STATUSES.contains(step.getStatus())) {
                step.setStatus(ApprovalStepStatus.SKIPPED);
                step.setActedAt(Instant.now());
                step.setComments("Skipped due to requisition cancellation");
            }
        }

        PurchaseRequisition saved = requisitionRepository.save(requisition);
        auditLogService.record("PURCHASE_REQUISITION", saved.getId(), AuditAction.CANCEL, actor,
                "Cancelled requisition " + saved.getRequisitionNumber()
                        + (reason != null && !reason.isBlank() ? " — " + reason.trim() : ""));
        return requisitionMapper.toResponse(saved);
    }

    private void applyAndValidateRequisition(
            PurchaseRequisition requisition,
            RequisitionRequest request,
            Long excludeRequisitionId
    ) {
        if (request.items() == null || request.items().isEmpty()) {
            throw new BusinessRuleException("At least one requisition line item is required");
        }

        Department department = departmentRepository.findById(request.departmentId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Department not found with id: " + request.departmentId()));
        validateDepartmentActive(department);

        ProcurementCategory category = categoryRepository.findById(request.categoryId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Procurement category not found with id: " + request.categoryId()));
        validateCategoryActive(category);

        Supplier preferredSupplier = resolveAndValidateSupplier(request.preferredSupplierId());

        requisition.setTitle(request.title().trim());
        requisition.setDescription(request.description());
        requisition.setDepartment(department);
        requisition.setCategory(category);
        requisition.setPreferredSupplier(preferredSupplier);
        requisition.setCurrency(normalizeCurrency(request.currency()));
        requisition.setNeededByDate(request.neededByDate());

        List<RequisitionItem> newItems = new java.util.ArrayList<>();
        BigDecimal grandTotal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        int lineNumber = 1;
        for (RequisitionItemRequest itemReq : request.items()) {
            RequisitionItem item = buildRequisitionItem(requisition, itemReq, lineNumber++);
            newItems.add(item);
            grandTotal = grandTotal.add(item.getLineTotal());
        }

        grandTotal = grandTotal.setScale(2, RoundingMode.HALF_UP);
        validateDepartmentBudget(department, grandTotal, excludeRequisitionId);

        if (requisition.getId() != null && !requisition.getItems().isEmpty()) {
            requisition.getItems().clear();
            requisitionRepository.flush();
        } else {
            requisition.getItems().clear();
        }
        requisition.getItems().addAll(newItems);
        requisition.setTotalAmount(grandTotal);
    }

    private RequisitionItem buildRequisitionItem(
            PurchaseRequisition requisition,
            RequisitionItemRequest itemReq,
            int lineNumber
    ) {
        if (itemReq.quantity() == null || itemReq.quantity() < 1) {
            throw new BusinessRuleException("Item quantity must be at least 1");
        }
        if (itemReq.unitPrice() == null || itemReq.unitPrice().compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessRuleException("Item unit price must be non-negative");
        }

        Supplier suggestedSupplier = resolveAndValidateSupplier(itemReq.suggestedSupplierId());

        BigDecimal unitPrice = itemReq.unitPrice().setScale(2, RoundingMode.HALF_UP);
        BigDecimal lineTotal = unitPrice
                .multiply(BigDecimal.valueOf(itemReq.quantity()))
                .setScale(2, RoundingMode.HALF_UP);

        RequisitionItem item = new RequisitionItem();
        item.setRequisition(requisition);
        item.setLineNumber(lineNumber);
        item.setItemName(itemReq.itemName().trim());
        item.setDescription(itemReq.description());
        item.setQuantity(itemReq.quantity());
        item.setUnitOfMeasure(
                itemReq.unitOfMeasure() != null && !itemReq.unitOfMeasure().isBlank()
                        ? itemReq.unitOfMeasure().trim().toUpperCase()
                        : "EA");
        item.setUnitPrice(unitPrice);
        item.setLineTotal(lineTotal);
        item.setSuggestedSupplier(suggestedSupplier);
        return item;
    }

    private Supplier resolveAndValidateSupplier(Long supplierId) {
        if (supplierId == null) {
            return null;
        }
        Supplier supplier = supplierRepository.findById(supplierId)
                .orElseThrow(() -> new ResourceNotFoundException("Supplier not found with id: " + supplierId));
        validateSupplierActive(supplier);
        return supplier;
    }

    private void validateDepartmentActive(Department department) {
        if (!department.isActive()) {
            throw new BusinessRuleException("Department is inactive: " + department.getCode());
        }
    }

    private void validateCategoryActive(ProcurementCategory category) {
        if (!category.isActive()) {
            throw new BusinessRuleException("Procurement category is inactive: " + category.getCode());
        }
    }

    private void validateSupplierActive(Supplier supplier) {
        if (supplier.getStatus() != SupplierStatus.ACTIVE) {
            throw new BusinessRuleException(
                    "Selected supplier is not ACTIVE: " + supplier.getSupplierCode()
                            + " (" + supplier.getStatus() + ")");
        }
    }

    private void validateDepartmentBudget(Department department, BigDecimal amount, Long excludeRequisitionId) {
        BigDecimal committed = requisitionRepository.sumCommittedSpendByDepartment(
                department.getId(), excludeRequisitionId);
        BigDecimal safeCommitted = committed != null ? committed : BigDecimal.ZERO;
        BigDecimal projected = safeCommitted.add(amount);
        if (projected.compareTo(department.getAnnualBudget()) > 0) {
            BigDecimal remaining = department.getAnnualBudget().subtract(safeCommitted);
            throw new BusinessRuleException(
                    "Requisition total " + amount + " exceeds remaining budget " + remaining
                            + " for department " + department.getCode());
        }
    }

    private String normalizeCurrency(String currency) {
        if (currency == null || currency.isBlank()) {
            return "USD";
        }
        return currency.trim().toUpperCase();
    }

    private String generateRequisitionNumber() {
        String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        return "REQ-" + Year.now().getValue() + "-" + suffix;
    }

    private void enforceRequesterOrManager(PurchaseRequisition requisition, User actor) {
        boolean isPrivileged = actor.getRoles().stream()
                .anyMatch(r -> r.getName() == RoleName.ADMIN || r.getName() == RoleName.PROCUREMENT_MANAGER);
        if (!isPrivileged && requisition.getRequester() != null
                && !requisition.getRequester().getUsername().equals(actor.getUsername())) {
            throw new AccessDeniedException("You can only modify your own purchase requisitions");
        }
    }

    private PurchaseRequisition findRequisitionOrThrow(Long id) {
        return requisitionRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Purchase requisition not found with id: " + id));
    }
}
