package com.vidzai.procurement.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.vidzai.procurement.dto.CategorySpendResponse;
import com.vidzai.procurement.dto.DepartmentSpendResponse;
import com.vidzai.procurement.dto.MonthlySpendTrendResponse;
import com.vidzai.procurement.dto.OrderAndReceiptStatsResponse;
import com.vidzai.procurement.dto.ProcurementKpiSummaryResponse;
import com.vidzai.procurement.dto.SupplierPerformanceResponse;
import com.vidzai.procurement.dto.SupplierSpendResponse;
import com.vidzai.procurement.entity.Department;
import com.vidzai.procurement.entity.GoodsReceipt;
import com.vidzai.procurement.entity.ProcurementCategory;
import com.vidzai.procurement.entity.PurchaseOrder;
import com.vidzai.procurement.entity.PurchaseRequisition;
import com.vidzai.procurement.entity.Supplier;
import com.vidzai.procurement.entity.enums.GoodsReceiptStatus;
import com.vidzai.procurement.entity.enums.POStatus;
import com.vidzai.procurement.entity.enums.SupplierStatus;
import com.vidzai.procurement.exception.BusinessRuleException;
import com.vidzai.procurement.repository.GoodsReceiptRepository;
import com.vidzai.procurement.repository.GoodsReceiptRepository.GoodsReceiptItemAnalyticsProjection;
import com.vidzai.procurement.repository.PurchaseOrderRepository;
import com.vidzai.procurement.repository.PurchaseOrderRepository.POItemAnalyticsProjection;
import com.vidzai.procurement.repository.SupplierRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ProcurementAnalyticsServiceTest {

    @Mock
    private PurchaseOrderRepository purchaseOrderRepository;
    @Mock
    private GoodsReceiptRepository goodsReceiptRepository;
    @Mock
    private SupplierRepository supplierRepository;

    private ProcurementAnalyticsService analyticsService;

    @BeforeEach
    void setUp() {
        analyticsService = new ProcurementAnalyticsService(
                purchaseOrderRepository,
                goodsReceiptRepository,
                supplierRepository
        );
    }

    @Test
    void handlesEmptyDatabaseCleanlyWithZeroMetrics() {
        when(purchaseOrderRepository.findAllForAnalytics(null, null)).thenReturn(List.of());
        when(purchaseOrderRepository.aggregateItemsForAnalytics(null, null)).thenReturn(List.of());
        when(goodsReceiptRepository.findAllForAnalytics(null, null)).thenReturn(List.of());
        when(goodsReceiptRepository.aggregateItemsForAnalytics(null, null)).thenReturn(List.of());
        when(supplierRepository.findByStatusOrderByNameAsc(SupplierStatus.ACTIVE)).thenReturn(List.of());
        when(supplierRepository.findAllByOrderByNameAsc()).thenReturn(List.of());

        ProcurementKpiSummaryResponse kpi = analyticsService.getKpiSummary(null, null);
        assertThat(kpi.totalSpend()).isEqualByComparingTo("0.00");
        assertThat(kpi.totalReceivedValue()).isEqualByComparingTo("0.00");
        assertThat(kpi.outstandingSpend()).isEqualByComparingTo("0.00");
        assertThat(kpi.averagePoValue()).isEqualByComparingTo("0.00");
        assertThat(kpi.totalPurchaseOrders()).isZero();
        assertThat(kpi.fulfillmentRatePercentage()).isEqualByComparingTo("0.00");
        assertThat(kpi.activeSuppliers()).isZero();

        assertThat(analyticsService.getSpendByDepartment(null, null)).isEmpty();
        assertThat(analyticsService.getSpendByCategory(null, null)).isEmpty();
        assertThat(analyticsService.getSpendBySupplier(null, null)).isEmpty();
        assertThat(analyticsService.getMonthlySpendTrends(null, null)).isEmpty();
        assertThat(analyticsService.getSupplierPerformance(null, null, null)).isEmpty();

        OrderAndReceiptStatsResponse stats = analyticsService.getOrderAndReceiptStats(null, null);
        assertThat(stats.totalPurchaseOrders()).isZero();
        assertThat(stats.totalGoodsReceipts()).isZero();
        assertThat(stats.totalCommittedSpend()).isEqualByComparingTo("0.00");
        assertThat(stats.poStatusBreakdown()).containsEntry(POStatus.DRAFT, 0L);
    }

    @Test
    void calculatesSpendGroupingsAndKpisWithoutDoubleCountingOrCancelledOrders() {
        Department itDept = department(1L, "IT", "Information Technology", "CC-1001", "10000.00");
        Department opsDept = department(2L, "OPS", "Operations", "CC-2001", "20000.00");
        ProcurementCategory hwCat = category(10L, "IT_HW", "IT Hardware");
        ProcurementCategory officeCat = category(11L, "OFFICE", "Office Supplies");
        Supplier sup1 = supplier(100L, "SUP-1001", "Apex Tech", SupplierStatus.ACTIVE, "4.80", "95.00");
        Supplier sup2 = supplier(101L, "SUP-1002", "Metro Office", SupplierStatus.ACTIVE, "4.20", "88.00");

        PurchaseOrder po1 = po(1L, "PO-1", itDept, hwCat, sup1, POStatus.RECEIVED, "3000.00",
                Instant.parse("2026-11-10T10:00:00Z"), LocalDate.of(2026, 11, 15));
        PurchaseOrder po2 = po(2L, "PO-2", opsDept, officeCat, sup2, POStatus.PARTIALLY_RECEIVED, "2000.00",
                Instant.parse("2026-12-01T10:00:00Z"), LocalDate.of(2026, 12, 10));
        PurchaseOrder po3 = po(3L, "PO-3", itDept, hwCat, sup1, POStatus.DRAFT, "5000.00",
                Instant.parse("2026-12-02T10:00:00Z"), null);
        PurchaseOrder po4 = po(4L, "PO-4", opsDept, officeCat, sup2, POStatus.CANCELLED, "9000.00",
                Instant.parse("2026-12-03T10:00:00Z"), null);

        GoodsReceipt gr1 = receipt(501L, po1, GoodsReceiptStatus.PARTIAL, Instant.parse("2026-11-12T08:00:00Z"));
        GoodsReceipt gr2 = receipt(502L, po1, GoodsReceiptStatus.COMPLETE, Instant.parse("2026-11-14T09:00:00Z"));
        GoodsReceipt gr3 = receipt(503L, po2, GoodsReceiptStatus.DISCREPANCY, Instant.parse("2026-12-03T12:00:00Z"));

        when(purchaseOrderRepository.findAllForAnalytics(null, null)).thenReturn(List.of(po1, po2, po3, po4));
        when(purchaseOrderRepository.aggregateItemsForAnalytics(null, null)).thenReturn(List.of(
                poItemAgg(1L, 10L, 10L, new BigDecimal("3000.00")),
                poItemAgg(2L, 20L, 10L, new BigDecimal("1000.00")),
                poItemAgg(3L, 5L, 0L, BigDecimal.ZERO)
        ));
        when(goodsReceiptRepository.findAllForAnalytics(null, null)).thenReturn(List.of(gr1, gr2, gr3));
        when(goodsReceiptRepository.aggregateItemsForAnalytics(null, null)).thenReturn(List.of(
                grItemAgg(501L, 4L, 4L, 0L, new BigDecimal("1200.00")),
                grItemAgg(502L, 6L, 6L, 0L, new BigDecimal("1800.00")),
                grItemAgg(503L, 10L, 8L, 2L, new BigDecimal("1000.00"))
        ));
        when(supplierRepository.findByStatusOrderByNameAsc(SupplierStatus.ACTIVE)).thenReturn(List.of(sup1, sup2));

        ProcurementKpiSummaryResponse kpi = analyticsService.getKpiSummary(null, null);
        // Only po1 (3000) + po2 (2000) count in committed spend (draft/cancelled excluded; multiple receipts not double-counted)
        assertThat(kpi.totalSpend()).isEqualByComparingTo("5000.00");
        assertThat(kpi.totalReceivedValue()).isEqualByComparingTo("4000.00");
        assertThat(kpi.outstandingSpend()).isEqualByComparingTo("1000.00");
        assertThat(kpi.averagePoValue()).isEqualByComparingTo("2500.00");
        assertThat(kpi.totalPurchaseOrders()).isEqualTo(4);
        assertThat(kpi.draftPurchaseOrders()).isEqualTo(1);
        assertThat(kpi.pendingPurchaseOrders()).isEqualTo(2); // po2 + po3
        assertThat(kpi.completedPurchaseOrders()).isEqualTo(1); // po1
        assertThat(kpi.cancelledPurchaseOrders()).isEqualTo(1); // po4
        assertThat(kpi.totalGoodsReceipts()).isEqualTo(3);
        assertThat(kpi.fulfillmentRatePercentage()).isEqualByComparingTo("66.67"); // 20 of 30 units
        assertThat(kpi.qualityAcceptanceRatePercentage()).isEqualByComparingTo("90.00"); // 18 of 20 units

        List<DepartmentSpendResponse> deptSpend = analyticsService.getSpendByDepartment(null, null);
        assertThat(deptSpend).hasSize(2);
        assertThat(deptSpend.get(0).departmentCode()).isEqualTo("IT");
        assertThat(deptSpend.get(0).totalSpend()).isEqualByComparingTo("3000.00");
        assertThat(deptSpend.get(0).budgetUtilizationPercentage()).isEqualByComparingTo("30.00");
        assertThat(deptSpend.get(0).shareOfTotalSpendPercentage()).isEqualByComparingTo("60.00");

        List<CategorySpendResponse> catSpend = analyticsService.getSpendByCategory(null, null);
        assertThat(catSpend).hasSize(2);
        assertThat(catSpend.get(0).categoryCode()).isEqualTo("IT_HW");
        assertThat(catSpend.get(0).totalSpend()).isEqualByComparingTo("3000.00");

        List<SupplierSpendResponse> supSpend = analyticsService.getSpendBySupplier(null, null);
        assertThat(supSpend).hasSize(2);
        assertThat(supSpend.get(0).supplierCode()).isEqualTo("SUP-1001");
        assertThat(supSpend.get(0).totalSpend()).isEqualByComparingTo("3000.00");

        List<MonthlySpendTrendResponse> trends = analyticsService.getMonthlySpendTrends(null, null);
        assertThat(trends).hasSize(2);
        assertThat(trends.get(0).yearMonth()).isEqualTo("2026-11");
        assertThat(trends.get(0).totalSpend()).isEqualByComparingTo("3000.00");
        assertThat(trends.get(0).goodsReceiptCount()).isEqualTo(2);
        assertThat(trends.get(1).yearMonth()).isEqualTo("2026-12");
        assertThat(trends.get(1).totalSpend()).isEqualByComparingTo("2000.00");
        assertThat(trends.get(1).receivedValue()).isEqualByComparingTo("1000.00");
    }

    @Test
    void calculatesSupplierPerformanceAndValidatesDateRange() {
        Department itDept = department(1L, "IT", "Information Technology", "CC-1001", "10000.00");
        ProcurementCategory hwCat = category(10L, "IT_HW", "IT Hardware");
        Supplier sup1 = supplier(100L, "SUP-1001", "Apex Tech", SupplierStatus.ACTIVE, "4.75", "96.50");
        Supplier sup2 = supplier(101L, "SUP-1002", "CloudScale", SupplierStatus.ACTIVE, "4.50", "98.00");

        // sup1: 1 on-time delivery (due Nov 15, received Nov 14), 1 late delivery (due Dec 01, received Dec 04) -> 50.00%
        PurchaseOrder po1 = po(1L, "PO-1", itDept, hwCat, sup1, POStatus.RECEIVED, "4000.00",
                Instant.parse("2026-11-10T10:00:00Z"), LocalDate.of(2026, 11, 15));
        PurchaseOrder po2 = po(2L, "PO-2", itDept, hwCat, sup1, POStatus.CLOSED, "1000.00",
                Instant.parse("2026-11-25T10:00:00Z"), LocalDate.of(2026, 12, 1));

        GoodsReceipt gr1 = receipt(601L, po1, GoodsReceiptStatus.COMPLETE, Instant.parse("2026-11-14T15:00:00Z"));
        GoodsReceipt gr2 = receipt(602L, po2, GoodsReceiptStatus.COMPLETE, Instant.parse("2026-12-04T09:00:00Z"));

        when(supplierRepository.findAllByOrderByNameAsc()).thenReturn(List.of(sup1, sup2));
        when(purchaseOrderRepository.findAllForAnalytics(any(), any())).thenReturn(List.of(po1, po2));
        when(purchaseOrderRepository.aggregateItemsForAnalytics(any(), any())).thenReturn(List.of(
                poItemAgg(1L, 4L, 4L, new BigDecimal("4000.00")),
                poItemAgg(2L, 2L, 2L, new BigDecimal("1000.00"))
        ));
        when(goodsReceiptRepository.findAllForAnalytics(any(), any())).thenReturn(List.of(gr1, gr2));
        when(goodsReceiptRepository.aggregateItemsForAnalytics(any(), any())).thenReturn(List.of(
                grItemAgg(601L, 4L, 4L, 0L, new BigDecimal("4000.00")),
                grItemAgg(602L, 2L, 2L, 0L, new BigDecimal("1000.00"))
        ));

        LocalDate start = LocalDate.of(2026, 11, 1);
        LocalDate end = LocalDate.of(2026, 12, 31);
        List<SupplierPerformanceResponse> perf = analyticsService.getSupplierPerformance(start, end, null);

        assertThat(perf).hasSize(2);
        SupplierPerformanceResponse apexPerf = perf.get(0);
        assertThat(apexPerf.supplierCode()).isEqualTo("SUP-1001");
        assertThat(apexPerf.totalPurchaseOrders()).isEqualTo(2);
        assertThat(apexPerf.completedPurchaseOrders()).isEqualTo(2);
        assertThat(apexPerf.evaluatedDeliveries()).isEqualTo(2);
        assertThat(apexPerf.onTimeDeliveries()).isEqualTo(1);
        assertThat(apexPerf.measuredOnTimeDeliveryRate()).isEqualByComparingTo("50.00");
        assertThat(apexPerf.onTimeDeliveryPercentage()).isEqualByComparingTo("50.00");
        assertThat(apexPerf.fulfillmentRatePercentage()).isEqualByComparingTo("100.00");

        // sup2 has no deliveries in window -> falls back to profile configured on-time rate
        SupplierPerformanceResponse cloudPerf = perf.get(1);
        assertThat(cloudPerf.supplierCode()).isEqualTo("SUP-1002");
        assertThat(cloudPerf.measuredOnTimeDeliveryRate()).isNull();
        assertThat(cloudPerf.onTimeDeliveryPercentage()).isEqualByComparingTo("98.00");

        verify(purchaseOrderRepository).findAllForAnalytics(
                Instant.parse("2026-11-01T00:00:00Z"),
                Instant.parse("2027-01-01T00:00:00Z")
        );

        assertThatThrownBy(() -> analyticsService.getKpiSummary(
                LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 1)))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("startDate");
    }

    private Department department(Long id, String code, String name, String cc, String budget) {
        Department d = new Department();
        d.setId(id);
        d.setCode(code);
        d.setName(name);
        d.setCostCenter(cc);
        d.setAnnualBudget(new BigDecimal(budget));
        return d;
    }

    private ProcurementCategory category(Long id, String code, String name) {
        ProcurementCategory c = new ProcurementCategory();
        c.setId(id);
        c.setCode(code);
        c.setName(name);
        return c;
    }

    private Supplier supplier(Long id, String code, String name, SupplierStatus status, String rating, String otd) {
        Supplier s = new Supplier();
        s.setId(id);
        s.setSupplierCode(code);
        s.setName(name);
        s.setStatus(status);
        s.setRating(new BigDecimal(rating));
        s.setOnTimeDeliveryRate(new BigDecimal(otd));
        s.setComplianceVerified(true);
        return s;
    }

    private PurchaseOrder po(
            Long id,
            String number,
            Department dept,
            ProcurementCategory category,
            Supplier supplier,
            POStatus status,
            String total,
            Instant createdAt,
            LocalDate expectedDeliveryDate
    ) {
        PurchaseRequisition req = new PurchaseRequisition();
        req.setId(id + 5000);
        req.setCategory(category);

        PurchaseOrder po = new PurchaseOrder();
        po.setId(id);
        po.setPoNumber(number);
        po.setDepartment(dept);
        po.setRequisition(req);
        po.setSupplier(supplier);
        po.setStatus(status);
        po.setTotalAmount(new BigDecimal(total));
        po.setCreatedAt(createdAt);
        po.setExpectedDeliveryDate(expectedDeliveryDate);
        return po;
    }

    private GoodsReceipt receipt(Long id, PurchaseOrder po, GoodsReceiptStatus status, Instant receivedAt) {
        GoodsReceipt gr = new GoodsReceipt();
        gr.setId(id);
        gr.setReceiptNumber("GRN-" + id);
        gr.setPurchaseOrder(po);
        gr.setStatus(status);
        gr.setReceivedAt(receivedAt);
        return gr;
    }

    private POItemAnalyticsProjection poItemAgg(Long poId, long ordered, long received, BigDecimal receivedVal) {
        return new POItemAnalyticsProjection() {
            @Override
            public Long getPurchaseOrderId() {
                return poId;
            }

            @Override
            public Long getTotalOrderedQuantity() {
                return ordered;
            }

            @Override
            public Long getTotalReceivedQuantity() {
                return received;
            }

            @Override
            public BigDecimal getTotalReceivedValue() {
                return receivedVal;
            }
        };
    }

    private GoodsReceiptItemAnalyticsProjection grItemAgg(
            Long grId, long received, long accepted, long rejected, BigDecimal value
    ) {
        return new GoodsReceiptItemAnalyticsProjection() {
            @Override
            public Long getGoodsReceiptId() {
                return grId;
            }

            @Override
            public Long getTotalReceivedQuantity() {
                return received;
            }

            @Override
            public Long getTotalAcceptedQuantity() {
                return accepted;
            }

            @Override
            public Long getTotalRejectedQuantity() {
                return rejected;
            }

            @Override
            public BigDecimal getTotalReceivedValue() {
                return value;
            }
        };
    }
}
