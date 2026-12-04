package com.vidzai.procurement.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.vidzai.procurement.dto.RequisitionItemRequest;
import com.vidzai.procurement.dto.RequisitionRequest;
import com.vidzai.procurement.dto.RequisitionResponse;
import com.vidzai.procurement.entity.ApprovalStep;
import com.vidzai.procurement.entity.Department;
import com.vidzai.procurement.entity.ProcurementCategory;
import com.vidzai.procurement.entity.PurchaseRequisition;
import com.vidzai.procurement.entity.Supplier;
import com.vidzai.procurement.entity.User;
import com.vidzai.procurement.entity.enums.ApprovalStepStatus;
import com.vidzai.procurement.entity.enums.AuditAction;
import com.vidzai.procurement.entity.enums.RequisitionStatus;
import com.vidzai.procurement.entity.enums.SupplierStatus;
import com.vidzai.procurement.exception.BusinessRuleException;
import com.vidzai.procurement.exception.ResourceNotFoundException;
import com.vidzai.procurement.mapper.RequisitionMapper;
import com.vidzai.procurement.repository.DepartmentRepository;
import com.vidzai.procurement.repository.ProcurementCategoryRepository;
import com.vidzai.procurement.repository.PurchaseRequisitionRepository;
import com.vidzai.procurement.repository.SupplierRepository;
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
class RequisitionServiceTest {

    @Mock
    private PurchaseRequisitionRepository requisitionRepository;
    @Mock
    private DepartmentRepository departmentRepository;
    @Mock
    private ProcurementCategoryRepository categoryRepository;
    @Mock
    private SupplierRepository supplierRepository;
    @Mock
    private AuditLogService auditLogService;
    @Mock
    private CurrentUserService currentUserService;

    private RequisitionService requisitionService;
    private User requester;
    private Department itDept;
    private ProcurementCategory hwCategory;
    private Supplier activeSupplier;

    @BeforeEach
    void setUp() {
        requisitionService = new RequisitionService(
                requisitionRepository,
                departmentRepository,
                categoryRepository,
                supplierRepository,
                new RequisitionMapper(),
                auditLogService,
                currentUserService
        );

        requester = new User();
        requester.setId(4L);
        requester.setUsername("requester.it");
        requester.setFullName("Sneha Patel");

        itDept = new Department();
        itDept.setId(1L);
        itDept.setCode("IT");
        itDept.setName("Information Technology");
        itDept.setAnnualBudget(new BigDecimal("100000.00"));
        itDept.setActive(true);

        hwCategory = new ProcurementCategory();
        hwCategory.setId(1L);
        hwCategory.setCode("IT_HW");
        hwCategory.setName("IT Hardware");
        hwCategory.setActive(true);

        activeSupplier = new Supplier();
        activeSupplier.setId(1L);
        activeSupplier.setSupplierCode("SUP-1001");
        activeSupplier.setName("Apex Enterprise Tech");
        activeSupplier.setStatus(SupplierStatus.ACTIVE);
    }

    @Test
    void createDraftCalculatesMultipleLineItemsWithBigDecimalPrecision() {
        when(currentUserService.resolveActor("requester.it", "requester.it")).thenReturn(requester);
        when(departmentRepository.findById(1L)).thenReturn(Optional.of(itDept));
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(hwCategory));
        when(supplierRepository.findById(1L)).thenReturn(Optional.of(activeSupplier));
        when(requisitionRepository.sumCommittedSpendByDepartment(1L, null)).thenReturn(new BigDecimal("20000.00"));
        when(requisitionRepository.save(any(PurchaseRequisition.class))).thenAnswer(inv -> {
            PurchaseRequisition r = inv.getArgument(0);
            r.setId(50L);
            return r;
        });

        RequisitionRequest request = new RequisitionRequest(
                "Q4 Developer Hardware",
                "Laptops and monitors for new hires",
                1L,
                1L,
                1L,
                "usd",
                LocalDate.now().plusDays(14),
                List.of(
                        new RequisitionItemRequest("Laptop Pro 16", "32GB RAM", 3, "EA", new BigDecimal("1499.99"), 1L),
                        new RequisitionItemRequest("4K Monitor", "27 inch USB-C", 4, null, new BigDecimal("349.50"), null)
                )
        );

        RequisitionResponse response = requisitionService.createDraft(request, "requester.it");

        assertThat(response.id()).isEqualTo(50L);
        assertThat(response.status()).isEqualTo(RequisitionStatus.DRAFT);
        assertThat(response.currency()).isEqualTo("USD");
        assertThat(response.requisitionNumber()).startsWith("REQ-");
        assertThat(response.items()).hasSize(2);
        assertThat(response.items().get(0).lineNumber()).isEqualTo(1);
        assertThat(response.items().get(0).lineTotal()).isEqualByComparingTo("4499.97");
        assertThat(response.items().get(1).lineNumber()).isEqualTo(2);
        assertThat(response.items().get(1).unitOfMeasure()).isEqualTo("EA");
        assertThat(response.items().get(1).lineTotal()).isEqualByComparingTo("1398.00");
        assertThat(response.totalAmount()).isEqualByComparingTo("5897.97");
        verify(auditLogService).record(eq("PURCHASE_REQUISITION"), eq(50L), eq(AuditAction.CREATE), eq(requester), any());
    }

    @Test
    void updateRequisitionSucceedsInDraftOrReturnedAndFailsWhenApproved() {
        PurchaseRequisition existing = buildRequisition(60L, RequisitionStatus.RETURNED_FOR_CHANGES);
        when(requisitionRepository.findById(60L)).thenReturn(Optional.of(existing));
        when(departmentRepository.findById(1L)).thenReturn(Optional.of(itDept));
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(hwCategory));
        when(requisitionRepository.sumCommittedSpendByDepartment(1L, 60L)).thenReturn(BigDecimal.ZERO);
        when(requisitionRepository.save(any(PurchaseRequisition.class))).thenAnswer(inv -> inv.getArgument(0));
        when(currentUserService.resolveActor("requester.it", "requester.it")).thenReturn(requester);

        RequisitionRequest updateReq = new RequisitionRequest(
                "Updated Hardware Request",
                "Adjusted quantities",
                1L,
                1L,
                null,
                "USD",
                LocalDate.now().plusDays(10),
                List.of(new RequisitionItemRequest("Docking Station", "Thunderbolt", 2, "EA", new BigDecimal("250.00"), null))
        );

        RequisitionResponse updated = requisitionService.updateRequisition(60L, updateReq, "requester.it");
        assertThat(updated.title()).isEqualTo("Updated Hardware Request");
        assertThat(updated.totalAmount()).isEqualByComparingTo("500.00");
        assertThat(updated.items()).hasSize(1);

        existing.setStatus(RequisitionStatus.APPROVED);
        assertThatThrownBy(() -> requisitionService.updateRequisition(60L, updateReq, "requester.it"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("cannot be edited");
    }

    @Test
    void inactiveCategoryAndInactiveSupplierAreRejected() {
        when(currentUserService.resolveActor("requester.it", "requester.it")).thenReturn(requester);
        when(departmentRepository.findById(1L)).thenReturn(Optional.of(itDept));

        ProcurementCategory inactiveCat = new ProcurementCategory();
        inactiveCat.setId(2L);
        inactiveCat.setCode("OLD_CAT");
        inactiveCat.setActive(false);
        when(categoryRepository.findById(2L)).thenReturn(Optional.of(inactiveCat));

        RequisitionRequest badCatReq = new RequisitionRequest(
                "Test",
                null,
                1L,
                2L,
                null,
                "USD",
                null,
                List.of(new RequisitionItemRequest("Item A", null, 1, "EA", new BigDecimal("100.00"), null))
        );

        assertThatThrownBy(() -> requisitionService.createDraft(badCatReq, "requester.it"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("category is inactive");

        when(categoryRepository.findById(1L)).thenReturn(Optional.of(hwCategory));
        Supplier blacklisted = new Supplier();
        blacklisted.setId(9L);
        blacklisted.setSupplierCode("SUP-9999");
        blacklisted.setStatus(SupplierStatus.BLACKLISTED);
        when(supplierRepository.findById(9L)).thenReturn(Optional.of(blacklisted));

        RequisitionRequest badSupplierReq = new RequisitionRequest(
                "Test",
                null,
                1L,
                1L,
                9L,
                "USD",
                null,
                List.of(new RequisitionItemRequest("Item A", null, 1, "EA", new BigDecimal("100.00"), null))
        );

        assertThatThrownBy(() -> requisitionService.createDraft(badSupplierReq, "requester.it"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("not ACTIVE");
    }

    @Test
    void budgetValidationBlocksRequestsExceedingRemainingDepartmentBudget() {
        when(currentUserService.resolveActor("requester.it", "requester.it")).thenReturn(requester);
        when(departmentRepository.findById(1L)).thenReturn(Optional.of(itDept));
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(hwCategory));
        when(requisitionRepository.sumCommittedSpendByDepartment(1L, null)).thenReturn(new BigDecimal("95000.00"));

        RequisitionRequest overBudget = new RequisitionRequest(
                "Over Budget Server",
                null,
                1L,
                1L,
                null,
                "USD",
                null,
                List.of(new RequisitionItemRequest("Rack Server", null, 1, "EA", new BigDecimal("6000.00"), null))
        );

        assertThatThrownBy(() -> requisitionService.createDraft(overBudget, "requester.it"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("exceeds remaining budget 5000.00");
    }

    @Test
    void submitAndCancelRequisitionLifecycle() {
        PurchaseRequisition draft = buildRequisition(70L, RequisitionStatus.DRAFT);
        draft.setTotalAmount(new BigDecimal("1200.00"));
        com.vidzai.procurement.entity.RequisitionItem item = new com.vidzai.procurement.entity.RequisitionItem();
        item.setId(1L);
        item.setLineNumber(1);
        item.setItemName("Office Chair");
        item.setQuantity(2);
        item.setUnitPrice(new BigDecimal("600.00"));
        item.setLineTotal(new BigDecimal("1200.00"));
        item.setRequisition(draft);
        draft.getItems().add(item);

        when(requisitionRepository.findById(70L)).thenReturn(Optional.of(draft));
        when(requisitionRepository.sumCommittedSpendByDepartment(1L, 70L)).thenReturn(new BigDecimal("10000.00"));
        when(requisitionRepository.save(any(PurchaseRequisition.class))).thenAnswer(inv -> inv.getArgument(0));
        when(currentUserService.resolveActor("requester.it", "requester.it")).thenReturn(requester);

        RequisitionResponse submitted = requisitionService.submitRequisition(70L, "requester.it");
        assertThat(submitted.status()).isEqualTo(RequisitionStatus.SUBMITTED);
        assertThat(submitted.submittedAt()).isNotNull();
        verify(auditLogService).record(eq("PURCHASE_REQUISITION"), eq(70L), eq(AuditAction.SUBMIT), eq(requester), any());

        // Simulate open approval step before cancellation
        draft.setStatus(RequisitionStatus.PENDING_APPROVAL);
        ApprovalStep openStep = new ApprovalStep();
        openStep.setId(300L);
        openStep.setLevelOrder(1);
        openStep.setStatus(ApprovalStepStatus.PENDING);
        draft.getApprovalSteps().add(openStep);

        RequisitionResponse cancelled = requisitionService.cancelRequisition(70L, "No longer needed", "requester.it");
        assertThat(cancelled.status()).isEqualTo(RequisitionStatus.CANCELLED);
        assertThat(cancelled.rejectionReason()).isEqualTo("No longer needed");
        assertThat(openStep.getStatus()).isEqualTo(ApprovalStepStatus.SKIPPED);
        verify(auditLogService).record(eq("PURCHASE_REQUISITION"), eq(70L), eq(AuditAction.CANCEL), eq(requester), any());

        // Approved requisition cannot be cancelled
        draft.setStatus(RequisitionStatus.APPROVED);
        assertThatThrownBy(() -> requisitionService.cancelRequisition(70L, "Too late", "requester.it"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Cannot cancel requisition");
    }

    @Test
    void missingRequisitionAndInvalidInputsThrowExpectedExceptions() {
        when(requisitionRepository.findById(999L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> requisitionService.getRequisition(999L))
                .isInstanceOf(ResourceNotFoundException.class);

        when(currentUserService.resolveActor("requester.it", "requester.it")).thenReturn(requester);
        RequisitionRequest emptyItems = new RequisitionRequest(
                "Empty", null, 1L, 1L, null, "USD", null, List.of());

        assertThatThrownBy(() -> requisitionService.createDraft(emptyItems, "requester.it"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("At least one requisition line item");

        when(departmentRepository.findById(1L)).thenReturn(Optional.of(itDept));
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(hwCategory));
        RequisitionRequest negativePrice = new RequisitionRequest(
                "Negative Price",
                null,
                1L,
                1L,
                null,
                "USD",
                null,
                List.of(new RequisitionItemRequest("Item", null, 1, "EA", new BigDecimal("-5.00"), null))
        );

        assertThatThrownBy(() -> requisitionService.createDraft(negativePrice, "requester.it"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("non-negative");
    }

    private PurchaseRequisition buildRequisition(Long id, RequisitionStatus status) {
        PurchaseRequisition req = new PurchaseRequisition();
        req.setId(id);
        req.setRequisitionNumber("REQ-2026-000" + id);
        req.setTitle("Sample Requisition");
        req.setRequester(requester);
        req.setDepartment(itDept);
        req.setCategory(hwCategory);
        req.setStatus(status);
        req.setTotalAmount(BigDecimal.ZERO);
        req.setCurrency("USD");
        return req;
    }
}
