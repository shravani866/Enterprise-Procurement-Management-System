package com.vidzai.procurement.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.vidzai.procurement.dto.GoodsReceiptCreateRequest;
import com.vidzai.procurement.dto.GoodsReceiptItemRequest;
import com.vidzai.procurement.dto.GoodsReceiptResponse;
import com.vidzai.procurement.entity.GoodsReceipt;
import com.vidzai.procurement.entity.POItem;
import com.vidzai.procurement.entity.PurchaseOrder;
import com.vidzai.procurement.entity.Supplier;
import com.vidzai.procurement.entity.User;
import com.vidzai.procurement.entity.enums.AuditAction;
import com.vidzai.procurement.entity.enums.GoodsReceiptStatus;
import com.vidzai.procurement.entity.enums.POStatus;
import com.vidzai.procurement.exception.BusinessRuleException;
import com.vidzai.procurement.exception.ResourceNotFoundException;
import com.vidzai.procurement.mapper.GoodsReceiptMapper;
import com.vidzai.procurement.repository.GoodsReceiptRepository;
import com.vidzai.procurement.repository.PurchaseOrderRepository;
import com.vidzai.procurement.service.workflow.PurchaseOrderStateMachine;
import jakarta.persistence.OptimisticLockException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class GoodsReceiptServiceTest {

    @Mock
    private GoodsReceiptRepository goodsReceiptRepository;
    @Mock
    private PurchaseOrderRepository purchaseOrderRepository;
    @Mock
    private AuditLogService auditLogService;
    @Mock
    private CurrentUserService currentUserService;

    private GoodsReceiptService goodsReceiptService;
    private User receiver;
    private Supplier supplier;

    @BeforeEach
    void setUp() {
        goodsReceiptService = new GoodsReceiptService(
                goodsReceiptRepository,
                purchaseOrderRepository,
                new PurchaseOrderStateMachine(),
                new GoodsReceiptMapper(),
                auditLogService,
                currentUserService
        );

        receiver = new User();
        receiver.setId(2L);
        receiver.setUsername("proc.manager");
        receiver.setFullName("Priya Sharma");

        supplier = new Supplier();
        supplier.setId(1L);
        supplier.setSupplierCode("SUP-1001");
        supplier.setName("Apex Enterprise Tech");
    }

    @Test
    void recordFullGoodsReceiptCompletesPurchaseOrderAndCalculatesBigDecimalValue() {
        PurchaseOrder po = buildPo(100L, POStatus.ACKNOWLEDGED, 0, 0);
        when(purchaseOrderRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(po));
        when(currentUserService.resolveActor("proc.manager", "proc.manager")).thenReturn(receiver);
        when(purchaseOrderRepository.save(any(PurchaseOrder.class))).thenAnswer(inv -> inv.getArgument(0));
        when(goodsReceiptRepository.save(any(GoodsReceipt.class))).thenAnswer(inv -> {
            GoodsReceipt gr = inv.getArgument(0);
            gr.setId(500L);
            return gr;
        });

        GoodsReceiptCreateRequest req = new GoodsReceiptCreateRequest(
                100L,
                Instant.parse("2026-12-04T10:00:00Z"),
                "DN-2026-01",
                "All units inspected and sealed",
                0L,
                List.of(
                        new GoodsReceiptItemRequest(1001L, 4, null, null, "Batch A"),
                        new GoodsReceiptItemRequest(1002L, 5, 5, 0, "Complete")
                )
        );

        GoodsReceiptResponse response = goodsReceiptService.recordGoodsReceipt(req, "proc.manager");

        assertThat(response.status()).isEqualTo(GoodsReceiptStatus.COMPLETE);
        assertThat(response.purchaseOrderStatus()).isEqualTo(POStatus.RECEIVED);
        assertThat(response.totalReceivedValue()).isEqualByComparingTo("5300.00");
        assertThat(response.items()).hasSize(2);
        assertThat(response.items().get(0).previouslyReceivedQuantity()).isEqualTo(0);
        assertThat(response.items().get(0).cumulativeReceivedQuantity()).isEqualTo(4);
        assertThat(response.items().get(0).remainingQuantity()).isEqualTo(0);
        assertThat(po.getStatus()).isEqualTo(POStatus.RECEIVED);
        verify(auditLogService).record(eq("GOODS_RECEIPT"), eq(500L), eq(AuditAction.RECEIVE_GOODS), eq(receiver), any());
        verify(auditLogService).record(eq("PURCHASE_ORDER"), eq(100L), eq(AuditAction.STATUS_CHANGE), eq(receiver), any());
    }

    @Test
    void recordPartialAndThenFinalReceiptTracksCumulativeQuantities() {
        PurchaseOrder po = buildPo(101L, POStatus.ISSUED, 0, 0);
        when(purchaseOrderRepository.findByIdForUpdate(101L)).thenReturn(Optional.of(po));
        when(currentUserService.resolveActor(null, "proc.manager")).thenReturn(receiver);
        when(purchaseOrderRepository.save(any(PurchaseOrder.class))).thenAnswer(inv -> inv.getArgument(0));
        when(goodsReceiptRepository.save(any(GoodsReceipt.class))).thenAnswer(inv -> {
            GoodsReceipt gr = inv.getArgument(0);
            if (gr.getId() == null) {
                gr.setId(501L);
            }
            return gr;
        });

        GoodsReceiptResponse first = goodsReceiptService.recordGoodsReceipt(
                new GoodsReceiptCreateRequest(
                        101L, null, "DN-1", "Partial lot 1", null,
                        List.of(new GoodsReceiptItemRequest(1001L, 1, null, null, "Partial"))),
                null);

        assertThat(first.status()).isEqualTo(GoodsReceiptStatus.PARTIAL);
        assertThat(first.purchaseOrderStatus()).isEqualTo(POStatus.PARTIALLY_RECEIVED);
        assertThat(first.items().get(0).previouslyReceivedQuantity()).isEqualTo(0);
        assertThat(first.items().get(0).remainingQuantity()).isEqualTo(3);

        GoodsReceiptResponse second = goodsReceiptService.recordGoodsReceipt(
                new GoodsReceiptCreateRequest(
                        101L, null, "DN-2", "Final delivery with 1 damaged dock", null,
                        List.of(
                                new GoodsReceiptItemRequest(1001L, 3, 3, 0, "Remaining laptops"),
                                new GoodsReceiptItemRequest(1002L, 5, 4, 1, "1 dock cracked")
                        )),
                null);

        assertThat(second.status()).isEqualTo(GoodsReceiptStatus.DISCREPANCY);
        assertThat(second.purchaseOrderStatus()).isEqualTo(POStatus.RECEIVED);
        assertThat(second.items().get(0).previouslyReceivedQuantity()).isEqualTo(1);
        assertThat(second.items().get(0).cumulativeReceivedQuantity()).isEqualTo(4);
        assertThat(second.items().get(0).remainingQuantity()).isEqualTo(0);
    }

    @Test
    void rejectsOverReceivingAndZeroOrNegativeQuantities() {
        PurchaseOrder po = buildPo(102L, POStatus.PARTIALLY_RECEIVED, 3, 2);
        when(purchaseOrderRepository.findByIdForUpdate(102L)).thenReturn(Optional.of(po));
        when(currentUserService.resolveActor(null, "proc.manager")).thenReturn(receiver);

        GoodsReceiptCreateRequest overReceiveReq = new GoodsReceiptCreateRequest(
                102L, null, "DN-ERR", null, null,
                List.of(new GoodsReceiptItemRequest(1001L, 2, null, null, null)));

        assertThatThrownBy(() -> goodsReceiptService.recordGoodsReceipt(overReceiveReq, null))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("remaining=1");

        GoodsReceiptCreateRequest zeroQtyReq = new GoodsReceiptCreateRequest(
                102L, null, "DN-ZERO", null, null,
                List.of(new GoodsReceiptItemRequest(1001L, 0, null, null, null)));

        assertThatThrownBy(() -> goodsReceiptService.recordGoodsReceipt(zeroQtyReq, null))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("greater than zero");

        GoodsReceiptCreateRequest negativeQtyReq = new GoodsReceiptCreateRequest(
                102L, null, "DN-NEG", null, null,
                List.of(new GoodsReceiptItemRequest(1001L, -2, null, null, null)));

        assertThatThrownBy(() -> goodsReceiptService.recordGoodsReceipt(negativeQtyReq, null))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("greater than zero");

        verify(goodsReceiptRepository, never()).save(any());
    }

    @Test
    void rejectsNonReceivablePoMissingPoAndStaleVersion() {
        PurchaseOrder cancelledPo = buildPo(103L, POStatus.CANCELLED, 0, 0);
        PurchaseOrder closedPo = buildPo(104L, POStatus.CLOSED, 4, 5);
        PurchaseOrder issuedPo = buildPo(105L, POStatus.ISSUED, 0, 0);
        issuedPo.setVersion(2L);

        when(purchaseOrderRepository.findByIdForUpdate(103L)).thenReturn(Optional.of(cancelledPo));
        when(purchaseOrderRepository.findByIdForUpdate(104L)).thenReturn(Optional.of(closedPo));
        when(purchaseOrderRepository.findByIdForUpdate(105L)).thenReturn(Optional.of(issuedPo));
        when(purchaseOrderRepository.findByIdForUpdate(999L)).thenReturn(Optional.empty());

        List<GoodsReceiptItemRequest> items = List.of(new GoodsReceiptItemRequest(1001L, 1, null, null, null));

        assertThatThrownBy(() -> goodsReceiptService.recordGoodsReceipt(
                new GoodsReceiptCreateRequest(103L, null, null, null, null, items), null))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("CANCELLED");

        assertThatThrownBy(() -> goodsReceiptService.recordGoodsReceipt(
                new GoodsReceiptCreateRequest(104L, null, null, null, null, items), null))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("CLOSED");

        assertThatThrownBy(() -> goodsReceiptService.recordGoodsReceipt(
                new GoodsReceiptCreateRequest(105L, null, null, null, 1L, items), null))
                .isInstanceOf(OptimisticLockException.class)
                .hasMessageContaining("Expected version 1");

        assertThatThrownBy(() -> goodsReceiptService.recordGoodsReceipt(
                new GoodsReceiptCreateRequest(999L, null, null, null, null, items), null))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private PurchaseOrder buildPo(Long id, POStatus status, int item1Received, int item2Received) {
        PurchaseOrder po = new PurchaseOrder();
        po.setId(id);
        po.setPoNumber("PO-2026-" + id);
        po.setSupplier(supplier);
        po.setStatus(status);
        po.setCurrency("USD");
        po.setVersion(0L);

        POItem item1 = new POItem();
        item1.setId(1001L);
        item1.setPurchaseOrder(po);
        item1.setLineNumber(1);
        item1.setItemName("Laptop");
        item1.setQuantityOrdered(4);
        item1.setQuantityReceived(item1Received);
        item1.setUnitOfMeasure("EA");
        item1.setUnitPrice(new BigDecimal("1000.00"));
        item1.setLineTotal(new BigDecimal("4000.00"));

        POItem item2 = new POItem();
        item2.setId(1002L);
        item2.setPurchaseOrder(po);
        item2.setLineNumber(2);
        item2.setItemName("Dock");
        item2.setQuantityOrdered(5);
        item2.setQuantityReceived(item2Received);
        item2.setUnitOfMeasure("EA");
        item2.setUnitPrice(new BigDecimal("260.00"));
        item2.setLineTotal(new BigDecimal("1300.00"));

        po.getItems().addAll(List.of(item1, item2));
        po.setTotalAmount(new BigDecimal("5300.00"));
        return po;
    }
}
