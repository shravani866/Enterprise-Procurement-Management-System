package com.vidzai.procurement.service;

import com.vidzai.procurement.dto.AuditLogResponse;
import com.vidzai.procurement.dto.PurchaseOrderCreateRequest;
import com.vidzai.procurement.dto.PurchaseOrderResponse;
import com.vidzai.procurement.dto.PurchaseOrderUpdateRequest;
import com.vidzai.procurement.entity.POItem;
import com.vidzai.procurement.entity.PurchaseOrder;
import com.vidzai.procurement.entity.PurchaseRequisition;
import com.vidzai.procurement.entity.RequisitionItem;
import com.vidzai.procurement.entity.Supplier;
import com.vidzai.procurement.entity.User;
import com.vidzai.procurement.entity.enums.AuditAction;
import com.vidzai.procurement.entity.enums.POStatus;
import com.vidzai.procurement.entity.enums.RequisitionStatus;
import com.vidzai.procurement.entity.enums.SupplierStatus;
import com.vidzai.procurement.exception.BusinessRuleException;
import com.vidzai.procurement.exception.ResourceNotFoundException;
import com.vidzai.procurement.mapper.PurchaseOrderMapper;
import com.vidzai.procurement.repository.AuditLogRepository;
import com.vidzai.procurement.repository.PurchaseOrderRepository;
import com.vidzai.procurement.repository.PurchaseRequisitionRepository;
import com.vidzai.procurement.repository.SupplierRepository;
import com.vidzai.procurement.service.workflow.PurchaseOrderStateMachine;
import com.vidzai.procurement.service.workflow.PurchaseOrderStateMachine.POTrigger;
import com.vidzai.procurement.service.workflow.RequisitionStateMachine;
import com.vidzai.procurement.service.workflow.RequisitionStateMachine.RequisitionTrigger;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages purchase order creation from approved requisitions, draft editing,
 * lifecycle transitions via {@link PurchaseOrderStateMachine}, and PO audit history.
 */
@Service
public class PurchaseOrderService {

    private final PurchaseOrderRepository purchaseOrderRepository;
    private final PurchaseRequisitionRepository requisitionRepository;
    private final SupplierRepository supplierRepository;
    private final AuditLogRepository auditLogRepository;
    private final PurchaseOrderStateMachine poStateMachine;
    private final RequisitionStateMachine requisitionStateMachine;
    private final PurchaseOrderMapper poMapper;
    private final AuditLogService auditLogService;
    private final CurrentUserService currentUserService;

    public PurchaseOrderService(
            PurchaseOrderRepository purchaseOrderRepository,
            PurchaseRequisitionRepository requisitionRepository,
            SupplierRepository supplierRepository,
            AuditLogRepository auditLogRepository,
            PurchaseOrderStateMachine poStateMachine,
            RequisitionStateMachine requisitionStateMachine,
            PurchaseOrderMapper poMapper,
            AuditLogService auditLogService,
            CurrentUserService currentUserService
    ) {
        this.purchaseOrderRepository = purchaseOrderRepository;
        this.requisitionRepository = requisitionRepository;
        this.supplierRepository = supplierRepository;
        this.auditLogRepository = auditLogRepository;
        this.poStateMachine = poStateMachine;
        this.requisitionStateMachine = requisitionStateMachine;
        this.poMapper = poMapper;
        this.auditLogService = auditLogService;
        this.currentUserService = currentUserService;
    }

    /**
     * Lists purchase orders with optional status, supplier, and department filters.
     *
     * @param status       optional {@link POStatus} filter
     * @param supplierId   optional supplier ID filter
     * @param departmentId optional department ID filter
     * @return filtered list of {@link PurchaseOrderResponse}
     */
    @Transactional(readOnly = true)
    public List<PurchaseOrderResponse> listPurchaseOrders(POStatus status, Long supplierId, Long departmentId) {
        return purchaseOrderRepository.findAllByOrderByCreatedAtDesc().stream()
                .filter(po -> status == null || po.getStatus() == status)
                .filter(po -> supplierId == null || po.getSupplier().getId().equals(supplierId))
                .filter(po -> departmentId == null || po.getDepartment().getId().equals(departmentId))
                .map(poMapper::toResponse)
                .toList();
    }

    /**
     * Fetches a single purchase order and its line items.
     *
     * @param id purchase order primary key
     * @return {@link PurchaseOrderResponse}
     */
    @Transactional(readOnly = true)
    public PurchaseOrderResponse getPurchaseOrder(Long id) {
        return poMapper.toResponse(findPoOrThrow(id));
    }

    /**
     * Returns the audit trail entries recorded for a purchase order.
     *
     * @param id purchase order primary key
     * @return ordered list of {@link AuditLogResponse}
     */
    @Transactional(readOnly = true)
    public List<AuditLogResponse> getHistory(Long id) {
        findPoOrThrow(id);
        return auditLogRepository.findByEntityTypeAndEntityIdOrderByCreatedAtDesc("PURCHASE_ORDER", id)
                .stream()
                .map(poMapper::toAuditLogResponse)
                .toList();
    }

    /**
     * Generates a {@code DRAFT} purchase order from an {@code APPROVED} requisition,
     * copying line items, calculating BigDecimal totals, preventing duplicate POs,
     * and transitioning the source requisition to {@code CONVERTED_TO_PO}.
     *
     * @param request       PO generation payload
     * @param actorUsername optional acting username
     * @return created {@link PurchaseOrderResponse}
     */
    @Transactional
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT_MANAGER')")
    public PurchaseOrderResponse generateFromRequisition(PurchaseOrderCreateRequest request, String actorUsername) {
        PurchaseRequisition requisition = requisitionRepository.findById(request.requisitionId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Purchase requisition not found with id: " + request.requisitionId()));

        if (purchaseOrderRepository.existsByRequisitionId(requisition.getId())) {
            throw new BusinessRuleException(
                    "Purchase order already exists for requisition " + requisition.getRequisitionNumber());
        }
        if (requisition.getStatus() != RequisitionStatus.APPROVED) {
            throw new BusinessRuleException(
                    "Only APPROVED requisitions can generate a purchase order; current status: "
                            + requisition.getStatus());
        }
        if (requisition.getItems().isEmpty()) {
            throw new BusinessRuleException("Cannot generate purchase order from a requisition with no line items");
        }

        Supplier supplier = resolveSupplierForOrder(request.supplierId(), requisition.getPreferredSupplier());
        User buyer = currentUserService.resolveActor(actorUsername, "proc.manager");

        PurchaseOrder po = new PurchaseOrder();
        po.setPoNumber(generatePoNumber());
        po.setRequisition(requisition);
        po.setSupplier(supplier);
        po.setDepartment(requisition.getDepartment());
        po.setBuyer(buyer);
        po.setStatus(POStatus.DRAFT);
        po.setCurrency(requisition.getCurrency());
        po.setPaymentTerms(
                request.paymentTerms() != null && !request.paymentTerms().isBlank()
                        ? request.paymentTerms().trim()
                        : "NET_30");
        po.setShippingAddress(request.shippingAddress());
        po.setExpectedDeliveryDate(
                request.expectedDeliveryDate() != null
                        ? request.expectedDeliveryDate()
                        : requisition.getNeededByDate());

        BigDecimal grandTotal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        for (RequisitionItem reqItem : requisition.getItems()) {
            POItem poItem = buildPoItem(po, reqItem);
            po.getItems().add(poItem);
            grandTotal = grandTotal.add(poItem.getLineTotal());
        }
        po.setTotalAmount(grandTotal.setScale(2, RoundingMode.HALF_UP));

        requisitionStateMachine.transition(requisition, RequisitionTrigger.CONVERT_TO_PO);
        requisitionRepository.save(requisition);

        PurchaseOrder saved = purchaseOrderRepository.save(po);
        auditLogService.record("PURCHASE_ORDER", saved.getId(), AuditAction.CREATE, buyer,
                "Generated PO " + saved.getPoNumber() + " from requisition " + requisition.getRequisitionNumber()
                        + " total=" + saved.getTotalAmount());
        auditLogService.record("PURCHASE_REQUISITION", requisition.getId(), AuditAction.STATUS_CHANGE, buyer,
                "Converted requisition " + requisition.getRequisitionNumber() + " to PO " + saved.getPoNumber());
        return poMapper.toResponse(saved);
    }

    /**
     * Updates permitted commercial terms or supplier on a {@code DRAFT} purchase order.
     *
     * @param id            purchase order primary key
     * @param request       updated fields
     * @param actorUsername optional acting username
     * @return updated {@link PurchaseOrderResponse}
     */
    @Transactional
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT_MANAGER')")
    public PurchaseOrderResponse updateDraftOrder(
            Long id,
            PurchaseOrderUpdateRequest request,
            String actorUsername
    ) {
        PurchaseOrder po = findPoOrThrow(id);
        if (po.getStatus() != POStatus.DRAFT) {
            throw new BusinessRuleException(
                    "Purchase order can only be edited while in DRAFT status; current status: " + po.getStatus());
        }

        if (request.supplierId() != null) {
            Supplier supplier = resolveActiveSupplierById(request.supplierId());
            po.setSupplier(supplier);
        }
        if (request.paymentTerms() != null && !request.paymentTerms().isBlank()) {
            po.setPaymentTerms(request.paymentTerms().trim());
        }
        if (request.shippingAddress() != null) {
            po.setShippingAddress(request.shippingAddress().trim());
        }
        if (request.expectedDeliveryDate() != null) {
            po.setExpectedDeliveryDate(request.expectedDeliveryDate());
        }

        PurchaseOrder saved = purchaseOrderRepository.save(po);
        User actor = currentUserService.resolveActor(actorUsername, "proc.manager");
        auditLogService.record("PURCHASE_ORDER", saved.getId(), AuditAction.UPDATE, actor,
                "Updated draft PO " + saved.getPoNumber());
        return poMapper.toResponse(saved);
    }

    /**
     * Issues a {@code DRAFT} purchase order to an {@code ACTIVE} supplier.
     *
     * @param id            purchase order primary key
     * @param actorUsername optional acting username
     * @return updated {@link PurchaseOrderResponse} in {@code ISSUED}
     */
    @Transactional
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT_MANAGER')")
    public PurchaseOrderResponse issueOrder(Long id, String actorUsername) {
        PurchaseOrder po = findPoOrThrow(id);
        validateSupplierActive(po.getSupplier());

        poStateMachine.transition(po, POTrigger.ISSUE);
        po.setIssuedAt(Instant.now());

        PurchaseOrder saved = purchaseOrderRepository.save(po);
        User actor = currentUserService.resolveActor(actorUsername, "proc.manager");
        auditLogService.record("PURCHASE_ORDER", saved.getId(), AuditAction.ISSUE_PO, actor,
                "Issued PO " + saved.getPoNumber() + " to supplier " + saved.getSupplier().getSupplierCode());
        return poMapper.toResponse(saved);
    }

    /**
     * Records supplier acknowledgement of an {@code ISSUED} purchase order.
     *
     * @param id                   purchase order primary key
     * @param expectedDeliveryDate optional confirmed delivery date
     * @param actorUsername        optional acting username
     * @return updated {@link PurchaseOrderResponse} in {@code ACKNOWLEDGED}
     */
    @Transactional
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT_MANAGER')")
    public PurchaseOrderResponse acknowledgeOrder(
            Long id,
            LocalDate expectedDeliveryDate,
            String actorUsername
    ) {
        PurchaseOrder po = findPoOrThrow(id);
        poStateMachine.transition(po, POTrigger.ACKNOWLEDGE);
        po.setAcknowledgedAt(Instant.now());
        if (expectedDeliveryDate != null) {
            po.setExpectedDeliveryDate(expectedDeliveryDate);
        }

        PurchaseOrder saved = purchaseOrderRepository.save(po);
        User actor = currentUserService.resolveActor(actorUsername, "proc.manager");
        auditLogService.record("PURCHASE_ORDER", saved.getId(), AuditAction.ACKNOWLEDGE_PO, actor,
                "Supplier acknowledged PO " + saved.getPoNumber());
        return poMapper.toResponse(saved);
    }

    /**
     * Closes a fully {@code RECEIVED} purchase order.
     *
     * @param id            purchase order primary key
     * @param actorUsername optional acting username
     * @return updated {@link PurchaseOrderResponse} in {@code CLOSED}
     */
    @Transactional
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT_MANAGER')")
    public PurchaseOrderResponse closeOrder(Long id, String actorUsername) {
        PurchaseOrder po = findPoOrThrow(id);
        poStateMachine.transition(po, POTrigger.CLOSE);
        po.setClosedAt(Instant.now());

        PurchaseOrder saved = purchaseOrderRepository.save(po);
        User actor = currentUserService.resolveActor(actorUsername, "proc.manager");
        auditLogService.record("PURCHASE_ORDER", saved.getId(), AuditAction.CLOSE_PO, actor,
                "Closed PO " + saved.getPoNumber());
        return poMapper.toResponse(saved);
    }

    /**
     * Cancels a purchase order prior to goods receipt with a mandatory reason.
     *
     * @param id            purchase order primary key
     * @param reason        mandatory cancellation reason
     * @param actorUsername optional acting username
     * @return updated {@link PurchaseOrderResponse} in {@code CANCELLED}
     */
    @Transactional
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT_MANAGER')")
    public PurchaseOrderResponse cancelOrder(Long id, String reason, String actorUsername) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessRuleException("A cancellation reason is required");
        }
        PurchaseOrder po = findPoOrThrow(id);
        poStateMachine.transition(po, POTrigger.CANCEL);
        po.setCancellationReason(reason.trim());

        PurchaseOrder saved = purchaseOrderRepository.save(po);
        User actor = currentUserService.resolveActor(actorUsername, "proc.manager");
        auditLogService.record("PURCHASE_ORDER", saved.getId(), AuditAction.CANCEL, actor,
                "Cancelled PO " + saved.getPoNumber() + " — " + reason.trim());
        return poMapper.toResponse(saved);
    }

    private POItem buildPoItem(PurchaseOrder po, RequisitionItem reqItem) {
        BigDecimal unitPrice = reqItem.getUnitPrice().setScale(2, RoundingMode.HALF_UP);
        BigDecimal lineTotal = unitPrice
                .multiply(BigDecimal.valueOf(reqItem.getQuantity()))
                .setScale(2, RoundingMode.HALF_UP);

        POItem poItem = new POItem();
        poItem.setPurchaseOrder(po);
        poItem.setRequisitionItem(reqItem);
        poItem.setLineNumber(reqItem.getLineNumber());
        poItem.setItemName(reqItem.getItemName());
        poItem.setDescription(reqItem.getDescription());
        poItem.setQuantityOrdered(reqItem.getQuantity());
        poItem.setQuantityReceived(0);
        poItem.setUnitOfMeasure(reqItem.getUnitOfMeasure());
        poItem.setUnitPrice(unitPrice);
        poItem.setLineTotal(lineTotal);
        return poItem;
    }

    private Supplier resolveSupplierForOrder(Long requestedSupplierId, Supplier preferredSupplier) {
        if (requestedSupplierId != null) {
            return resolveActiveSupplierById(requestedSupplierId);
        }
        if (preferredSupplier == null) {
            throw new BusinessRuleException(
                    "Supplier ID is required because the requisition has no preferred supplier");
        }
        validateSupplierActive(preferredSupplier);
        return preferredSupplier;
    }

    private Supplier resolveActiveSupplierById(Long supplierId) {
        Supplier supplier = supplierRepository.findById(supplierId)
                .orElseThrow(() -> new ResourceNotFoundException("Supplier not found with id: " + supplierId));
        validateSupplierActive(supplier);
        return supplier;
    }

    private void validateSupplierActive(Supplier supplier) {
        if (supplier.getStatus() != SupplierStatus.ACTIVE) {
            throw new BusinessRuleException(
                    "Supplier is not ACTIVE: " + supplier.getSupplierCode() + " (" + supplier.getStatus() + ")");
        }
    }

    private String generatePoNumber() {
        String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        return "PO-" + Year.now().getValue() + "-" + suffix;
    }

    private PurchaseOrder findPoOrThrow(Long id) {
        return purchaseOrderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Purchase order not found with id: " + id));
    }
}
