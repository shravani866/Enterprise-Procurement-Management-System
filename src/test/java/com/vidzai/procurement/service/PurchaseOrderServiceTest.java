package com.vidzai.procurement.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.vidzai.procurement.dto.PurchaseOrderCreateRequest;
import com.vidzai.procurement.dto.PurchaseOrderResponse;
import com.vidzai.procurement.dto.PurchaseOrderUpdateRequest;
import com.vidzai.procurement.entity.Department;
import com.vidzai.procurement.entity.ProcurementCategory;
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
import com.vidzai.procurement.service.workflow.RequisitionStateMachine;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PurchaseOrderServiceTest {

    @Mock
    private PurchaseOrderRepository purchaseOrderRepository;
    @Mock
    private PurchaseRequisitionRepository requisitionRepository;
    @Mock
    private SupplierRepository supplierRepository;
    @Mock
    private AuditLogRepository auditLogRepository;
    @Mock
    private AuditLogService auditLogService;
    @Mock
    private CurrentUserService currentUserService;

    private PurchaseOrderStateMachine poStateMachine;
    private PurchaseOrderService poService;

    private Department itDept;
    private Supplier activeSupplier;
    private User buyer;

    @BeforeEach
    void setUp() {
        poStateMachine = new PurchaseOrderStateMachine();
        poService = new PurchaseOrderService(
                purchaseOrderRepository,
                requisitionRepository,
                supplierRepository,
                auditLogRepository,
                poStateMachine,
                new RequisitionStateMachine(),
                new PurchaseOrderMapper(),
                auditLogService,
                currentUserService
        );

        itDept = new Department();
        itDept.setId(1L);
        itDept.setCode("IT");
        itDept.setName("Information Technology");

        activeSupplier = new Supplier();
        activeSupplier.setId(1L);
        activeSupplier.setSupplierCode("SUP-1001");
        activeSupplier.setName("Apex Enterprise Tech");
        activeSupplier.setStatus(SupplierStatus.ACTIVE);

        buyer = new User();
        buyer.setId(2L);
        buyer.setUsername("proc.manager");
        buyer.setFullName("Priya Sharma");
    }

    @Test
    void generateFromApprovedRequisitionCopiesItemsCalculatesTotalsAndConvertsRequisition() {
        PurchaseRequisition req = buildApprovedRequisition(10L);
        when(requisitionRepository.findById(10L)).thenReturn(Optional.of(req));
        when(purchaseOrderRepository.existsByRequisitionId(10L)).thenReturn(false);
        when(currentUserService.resolveActor("proc.manager", "proc.manager")).thenReturn(buyer);
        when(purchaseOrderRepository.save(any(PurchaseOrder.class))).thenAnswer(inv -> {
            PurchaseOrder po = inv.getArgument(0);
            po.setId(100L);
            return po;
        });

        PurchaseOrderCreateRequest request = new PurchaseOrderCreateRequest(
                10L, null, "NET_45", "Bengaluru HQ", LocalDate.now().plusDays(14));

        PurchaseOrderResponse response = poService.generateFromRequisition(request, "proc.manager");

        assertThat(response.id()).isEqualTo(100L);
        assertThat(response.poNumber()).startsWith("PO-");
        assertThat(response.status()).isEqualTo(POStatus.DRAFT);
        assertThat(response.requisitionId()).isEqualTo(10L);
        assertThat(response.supplierId()).isEqualTo(1L);
        assertThat(response.paymentTerms()).isEqualTo("NET_45");
        assertThat(response.items()).hasSize(2);
        assertThat(response.items().get(0).lineTotal()).isEqualByComparingTo("2999.98");
        assertThat(response.items().get(0).quantityPending()).isEqualTo(2);
        assertThat(response.items().get(1).lineTotal()).isEqualByComparingTo("750.00");
        assertThat(response.totalAmount()).isEqualByComparingTo("3749.98");
        assertThat(response.fulfillmentPercentage()).isEqualByComparingTo("0.00");
        assertThat(req.getStatus()).isEqualTo(RequisitionStatus.CONVERTED_TO_PO);

        verify(auditLogService).record(eq("PURCHASE_ORDER"), eq(100L), eq(AuditAction.CREATE), eq(buyer), any());
    }

    @Test
    void duplicateOrUnapprovedRequisitionOrInactiveSupplierIsRejected() {
        PurchaseRequisition req = buildApprovedRequisition(11L);
        when(requisitionRepository.findById(11L)).thenReturn(Optional.of(req));
        when(purchaseOrderRepository.existsByRequisitionId(11L)).thenReturn(true);

        assertThatThrownBy(() -> poService.generateFromRequisition(
                new PurchaseOrderCreateRequest(11L, null, null, null, null), "proc.manager"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("already exists");

        when(purchaseOrderRepository.existsByRequisitionId(11L)).thenReturn(false);
        req.setStatus(RequisitionStatus.PENDING_APPROVAL);
        assertThatThrownBy(() -> poService.generateFromRequisition(
                new PurchaseOrderCreateRequest(11L, null, null, null, null), "proc.manager"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Only APPROVED requisitions");

        req.setStatus(RequisitionStatus.APPROVED);
        Supplier blacklisted = new Supplier();
        blacklisted.setId(9L);
        blacklisted.setSupplierCode("SUP-9999");
        blacklisted.setStatus(SupplierStatus.BLACKLISTED);
        when(supplierRepository.findById(9L)).thenReturn(Optional.of(blacklisted));

        assertThatThrownBy(() -> poService.generateFromRequisition(
                new PurchaseOrderCreateRequest(11L, 9L, null, null, null), "proc.manager"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("not ACTIVE");
    }

    @Test
    void validLifecycleTransitionsAndUpdateDraftRules() {
        PurchaseOrder po = buildPo(200L, POStatus.DRAFT);
        when(purchaseOrderRepository.findById(200L)).thenReturn(Optional.of(po));
        when(purchaseOrderRepository.save(any(PurchaseOrder.class))).thenAnswer(inv -> inv.getArgument(0));
        when(currentUserService.resolveActor("proc.manager", "proc.manager")).thenReturn(buyer);

        PurchaseOrderResponse updated = poService.updateDraftOrder(
                200L,
                new PurchaseOrderUpdateRequest(null, "NET_60", "Warehouse B", LocalDate.now().plusDays(10)),
                "proc.manager"
        );
        assertThat(updated.paymentTerms()).isEqualTo("NET_60");
        assertThat(updated.shippingAddress()).isEqualTo("Warehouse B");

        PurchaseOrderResponse issued = poService.issueOrder(200L, "proc.manager");
        assertThat(issued.status()).isEqualTo(POStatus.ISSUED);
        assertThat(issued.issuedAt()).isNotNull();

        // Editing non-DRAFT PO fails
        assertThatThrownBy(() -> poService.updateDraftOrder(
                200L, new PurchaseOrderUpdateRequest(null, "NET_15", null, null), "proc.manager"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("only be edited while in DRAFT");

        LocalDate confirmedDate = LocalDate.now().plusDays(7);
        PurchaseOrderResponse acknowledged = poService.acknowledgeOrder(200L, confirmedDate, "proc.manager");
        assertThat(acknowledged.status()).isEqualTo(POStatus.ACKNOWLEDGED);
        assertThat(acknowledged.acknowledgedAt()).isNotNull();
        assertThat(acknowledged.expectedDeliveryDate()).isEqualTo(confirmedDate);

        // Simulate RECEIVED status before closing
        po.setStatus(POStatus.RECEIVED);
        PurchaseOrderResponse closed = poService.closeOrder(200L, "proc.manager");
        assertThat(closed.status()).isEqualTo(POStatus.CLOSED);
        assertThat(closed.closedAt()).isNotNull();
    }

    @Test
    void invalidTransitionsAndCancellationRules() {
        PurchaseOrder po = buildPo(201L, POStatus.DRAFT);
        when(purchaseOrderRepository.findById(201L)).thenReturn(Optional.of(po));

        // Invalid direct transition DRAFT -> CLOSED
        assertThatThrownBy(() -> poService.closeOrder(201L, "proc.manager"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Invalid purchase order transition");

        // Invalid direct transition DRAFT -> ACKNOWLEDGED
        assertThatThrownBy(() -> poService.acknowledgeOrder(201L, null, "proc.manager"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Invalid purchase order transition");

        // Cancel requires non-blank reason
        assertThatThrownBy(() -> poService.cancelOrder(201L, "  ", "proc.manager"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("cancellation reason is required");

        // Valid cancel from DRAFT
        when(purchaseOrderRepository.save(any(PurchaseOrder.class))).thenAnswer(inv -> inv.getArgument(0));
        when(currentUserService.resolveActor("proc.manager", "proc.manager")).thenReturn(buyer);
        PurchaseOrderResponse cancelled = poService.cancelOrder(201L, "Budget reallocated", "proc.manager");
        assertThat(cancelled.status()).isEqualTo(POStatus.CANCELLED);
        assertThat(cancelled.cancellationReason()).isEqualTo("Budget reallocated");

        // Cannot cancel PARTIALLY_RECEIVED or CLOSED PO
        po.setStatus(POStatus.PARTIALLY_RECEIVED);
        assertThatThrownBy(() -> poService.cancelOrder(201L, "Too late", "proc.manager"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Invalid purchase order transition");

        when(purchaseOrderRepository.findById(999L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> poService.getPurchaseOrder(999L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private PurchaseRequisition buildApprovedRequisition(Long id) {
        PurchaseRequisition req = new PurchaseRequisition();
        req.setId(id);
        req.setRequisitionNumber("REQ-2026-" + id);
        req.setDepartment(itDept);
        req.setPreferredSupplier(activeSupplier);
        req.setStatus(RequisitionStatus.APPROVED);
        req.setCurrency("USD");
        req.setNeededByDate(LocalDate.now().plusDays(20));

        ProcurementCategory cat = new ProcurementCategory();
        cat.setId(1L);
        cat.setCode("IT_HW");
        req.setCategory(cat);

        RequisitionItem i1 = new RequisitionItem();
        i1.setId(1L);
        i1.setLineNumber(1);
        i1.setItemName("Workstation");
        i1.setQuantity(2);
        i1.setUnitOfMeasure("EA");
        i1.setUnitPrice(new BigDecimal("1499.99"));
        i1.setLineTotal(new BigDecimal("2999.98"));
        i1.setRequisition(req);

        RequisitionItem i2 = new RequisitionItem();
        i2.setId(2L);
        i2.setLineNumber(2);
        i2.setItemName("Monitor");
        i2.setQuantity(3);
        i2.setUnitOfMeasure("EA");
        i2.setUnitPrice(new BigDecimal("250.00"));
        i2.setLineTotal(new BigDecimal("750.00"));
        i2.setRequisition(req);

        req.setItems(List.of(i1, i2));
        req.setTotalAmount(new BigDecimal("3749.98"));
        return req;
    }

    private PurchaseOrder buildPo(Long id, POStatus status) {
        PurchaseOrder po = new PurchaseOrder();
        po.setId(id);
        po.setPoNumber("PO-2026-" + id);
        po.setSupplier(activeSupplier);
        po.setDepartment(itDept);
        po.setBuyer(buyer);
        po.setStatus(status);
        po.setCurrency("USD");
        po.setTotalAmount(new BigDecimal("1000.00"));
        return po;
    }
}
