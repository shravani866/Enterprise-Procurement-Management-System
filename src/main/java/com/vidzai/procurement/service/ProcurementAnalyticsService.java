package com.vidzai.procurement.service;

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
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Calculates real-time procurement spend analytics, category/department/supplier breakdowns,
 * monthly trends, order/receipt fulfillment KPIs, and supplier performance comparisons
 * using BigDecimal arithmetic and batch/aggregate queries to avoid N+1 and double-counting.
 */
@Service
public class ProcurementAnalyticsService {

    private static final BigDecimal ZERO_AMOUNT = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
    private static final BigDecimal HUNDRED = new BigDecimal("100.00");

    private final PurchaseOrderRepository purchaseOrderRepository;
    private final GoodsReceiptRepository goodsReceiptRepository;
    private final SupplierRepository supplierRepository;

    public ProcurementAnalyticsService(
            PurchaseOrderRepository purchaseOrderRepository,
            GoodsReceiptRepository goodsReceiptRepository,
            SupplierRepository supplierRepository
    ) {
        this.purchaseOrderRepository = purchaseOrderRepository;
        this.goodsReceiptRepository = goodsReceiptRepository;
        this.supplierRepository = supplierRepository;
    }

    /**
     * Computes headline procurement KPIs across purchase orders, goods receipts,
     * spend, fulfillment, and active suppliers within an optional date window.
     */
    @Transactional(readOnly = true)
    public ProcurementKpiSummaryResponse getKpiSummary(LocalDate startDate, LocalDate endDate) {
        DateWindow window = toDateWindow(startDate, endDate);
        List<PurchaseOrder> pos = purchaseOrderRepository.findAllForAnalytics(window.from(), window.to());
        Map<Long, POItemAnalyticsProjection> poItemAggs = indexPoItemAggregates(window);
        List<GoodsReceipt> receipts = goodsReceiptRepository.findAllForAnalytics(window.from(), window.to());
        Map<Long, GoodsReceiptItemAnalyticsProjection> grItemAggs = indexReceiptItemAggregates(window);

        BigDecimal totalSpend = ZERO_AMOUNT;
        BigDecimal totalReceivedValue = ZERO_AMOUNT;
        long totalPos = pos.size();
        long draftPos = 0;
        long pendingPos = 0;
        long completedPos = 0;
        long cancelledPos = 0;
        long committedPoCount = 0;
        long totalUnitsOrdered = 0;
        long totalUnitsReceived = 0;

        for (PurchaseOrder po : pos) {
            POStatus status = po.getStatus();
            if (status == POStatus.DRAFT) {
                draftPos++;
                pendingPos++;
            } else if (status == POStatus.CANCELLED) {
                cancelledPos++;
            } else {
                committedPoCount++;
                totalSpend = totalSpend.add(safeAmount(po.getTotalAmount()));
                POItemAnalyticsProjection itemAgg = poItemAggs.get(po.getId());
                if (itemAgg != null) {
                    totalUnitsOrdered += safeLong(itemAgg.getTotalOrderedQuantity());
                    totalUnitsReceived += safeLong(itemAgg.getTotalReceivedQuantity());
                    totalReceivedValue = totalReceivedValue.add(safeAmount(itemAgg.getTotalReceivedValue()));
                }
                if (isCompletedStatus(status)) {
                    completedPos++;
                } else {
                    pendingPos++;
                }
            }
        }

        totalSpend = totalSpend.setScale(2, RoundingMode.HALF_UP);
        totalReceivedValue = totalReceivedValue.min(totalSpend).setScale(2, RoundingMode.HALF_UP);
        BigDecimal outstandingSpend = totalSpend.subtract(totalReceivedValue).max(ZERO_AMOUNT)
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal averagePoValue = committedPoCount > 0
                ? totalSpend.divide(BigDecimal.valueOf(committedPoCount), 2, RoundingMode.HALF_UP)
                : ZERO_AMOUNT;

        long completeReceipts = 0;
        long partialReceipts = 0;
        long discrepancyReceipts = 0;
        long totalUnitsAccepted = 0;
        long totalUnitsRejected = 0;

        for (GoodsReceipt gr : receipts) {
            if (gr.getStatus() == GoodsReceiptStatus.COMPLETE) {
                completeReceipts++;
            } else if (gr.getStatus() == GoodsReceiptStatus.PARTIAL) {
                partialReceipts++;
            } else if (gr.getStatus() == GoodsReceiptStatus.DISCREPANCY) {
                discrepancyReceipts++;
            }
            GoodsReceiptItemAnalyticsProjection agg = grItemAggs.get(gr.getId());
            if (agg != null) {
                totalUnitsAccepted += safeLong(agg.getTotalAcceptedQuantity());
                totalUnitsRejected += safeLong(agg.getTotalRejectedQuantity());
            }
        }

        long activeSuppliers = supplierRepository.findByStatusOrderByNameAsc(SupplierStatus.ACTIVE).size();

        return new ProcurementKpiSummaryResponse(
                startDate,
                endDate,
                totalSpend,
                totalReceivedValue,
                outstandingSpend,
                averagePoValue,
                totalPos,
                draftPos,
                pendingPos,
                completedPos,
                cancelledPos,
                receipts.size(),
                completeReceipts,
                partialReceipts,
                discrepancyReceipts,
                totalUnitsOrdered,
                totalUnitsReceived,
                totalUnitsAccepted,
                totalUnitsRejected,
                percentage(totalUnitsReceived, totalUnitsOrdered),
                percentage(totalUnitsAccepted, totalUnitsAccepted + totalUnitsRejected),
                activeSuppliers
        );
    }

    /**
     * Computes committed procurement spend grouped by department and ordered by spend descending.
     */
    @Transactional(readOnly = true)
    public List<DepartmentSpendResponse> getSpendByDepartment(LocalDate startDate, LocalDate endDate) {
        DateWindow window = toDateWindow(startDate, endDate);
        List<PurchaseOrder> pos = purchaseOrderRepository.findAllForAnalytics(window.from(), window.to());
        Map<Long, POItemAnalyticsProjection> poItemAggs = indexPoItemAggregates(window);

        Map<Long, DepartmentAccumulator> groups = new LinkedHashMap<>();
        BigDecimal overallSpend = ZERO_AMOUNT;

        for (PurchaseOrder po : pos) {
            if (!isCommittedSpendStatus(po.getStatus())) {
                continue;
            }
            Department dept = po.getDepartment();
            BigDecimal poAmount = safeAmount(po.getTotalAmount());
            BigDecimal poReceived = poItemAggs.containsKey(po.getId())
                    ? safeAmount(poItemAggs.get(po.getId()).getTotalReceivedValue())
                    : ZERO_AMOUNT;
            overallSpend = overallSpend.add(poAmount);

            DepartmentAccumulator acc = groups.computeIfAbsent(dept.getId(), k -> new DepartmentAccumulator(dept));
            acc.poCount++;
            acc.totalSpend = acc.totalSpend.add(poAmount);
            acc.receivedValue = acc.receivedValue.add(poReceived);
        }

        final BigDecimal totalAllSpend = overallSpend.setScale(2, RoundingMode.HALF_UP);
        return groups.values().stream()
                .map(acc -> {
                    BigDecimal spend = acc.totalSpend.setScale(2, RoundingMode.HALF_UP);
                    BigDecimal budget = safeAmount(acc.department.getAnnualBudget());
                    return new DepartmentSpendResponse(
                            acc.department.getId(),
                            acc.department.getCode(),
                            acc.department.getName(),
                            acc.department.getCostCenter(),
                            budget,
                            acc.poCount,
                            spend,
                            acc.receivedValue.setScale(2, RoundingMode.HALF_UP),
                            percentage(spend, budget),
                            percentage(spend, totalAllSpend)
                    );
                })
                .sorted(Comparator.comparing(DepartmentSpendResponse::totalSpend).reversed()
                        .thenComparing(DepartmentSpendResponse::departmentName))
                .toList();
    }

    /**
     * Computes committed procurement spend grouped by procurement category via the originating requisition.
     */
    @Transactional(readOnly = true)
    public List<CategorySpendResponse> getSpendByCategory(LocalDate startDate, LocalDate endDate) {
        DateWindow window = toDateWindow(startDate, endDate);
        List<PurchaseOrder> pos = purchaseOrderRepository.findAllForAnalytics(window.from(), window.to());
        Map<Long, POItemAnalyticsProjection> poItemAggs = indexPoItemAggregates(window);

        Map<Long, CategoryAccumulator> groups = new LinkedHashMap<>();
        BigDecimal overallSpend = ZERO_AMOUNT;

        for (PurchaseOrder po : pos) {
            if (!isCommittedSpendStatus(po.getStatus())) {
                continue;
            }
            ProcurementCategory category = po.getRequisition() != null ? po.getRequisition().getCategory() : null;
            Long catId = category != null ? category.getId() : -1L;
            String catCode = category != null ? category.getCode() : "UNCATEGORIZED";
            String catName = category != null ? category.getName() : "Uncategorized";

            BigDecimal poAmount = safeAmount(po.getTotalAmount());
            BigDecimal poReceived = poItemAggs.containsKey(po.getId())
                    ? safeAmount(poItemAggs.get(po.getId()).getTotalReceivedValue())
                    : ZERO_AMOUNT;
            overallSpend = overallSpend.add(poAmount);

            CategoryAccumulator acc = groups.computeIfAbsent(
                    catId, k -> new CategoryAccumulator(category != null ? category.getId() : null, catCode, catName));
            acc.poCount++;
            acc.totalSpend = acc.totalSpend.add(poAmount);
            acc.receivedValue = acc.receivedValue.add(poReceived);
        }

        final BigDecimal totalAllSpend = overallSpend.setScale(2, RoundingMode.HALF_UP);
        return groups.values().stream()
                .map(acc -> {
                    BigDecimal spend = acc.totalSpend.setScale(2, RoundingMode.HALF_UP);
                    return new CategorySpendResponse(
                            acc.categoryId,
                            acc.categoryCode,
                            acc.categoryName,
                            acc.poCount,
                            spend,
                            acc.receivedValue.setScale(2, RoundingMode.HALF_UP),
                            percentage(spend, totalAllSpend)
                    );
                })
                .sorted(Comparator.comparing(CategorySpendResponse::totalSpend).reversed()
                        .thenComparing(CategorySpendResponse::categoryName))
                .toList();
    }

    /**
     * Computes committed procurement spend grouped by supplier and ordered by spend descending.
     */
    @Transactional(readOnly = true)
    public List<SupplierSpendResponse> getSpendBySupplier(LocalDate startDate, LocalDate endDate) {
        DateWindow window = toDateWindow(startDate, endDate);
        List<PurchaseOrder> pos = purchaseOrderRepository.findAllForAnalytics(window.from(), window.to());
        Map<Long, POItemAnalyticsProjection> poItemAggs = indexPoItemAggregates(window);

        Map<Long, SupplierSpendAccumulator> groups = new LinkedHashMap<>();
        BigDecimal overallSpend = ZERO_AMOUNT;

        for (PurchaseOrder po : pos) {
            if (!isCommittedSpendStatus(po.getStatus())) {
                continue;
            }
            Supplier supplier = po.getSupplier();
            BigDecimal poAmount = safeAmount(po.getTotalAmount());
            BigDecimal poReceived = poItemAggs.containsKey(po.getId())
                    ? safeAmount(poItemAggs.get(po.getId()).getTotalReceivedValue())
                    : ZERO_AMOUNT;
            overallSpend = overallSpend.add(poAmount);

            SupplierSpendAccumulator acc = groups.computeIfAbsent(
                    supplier.getId(), k -> new SupplierSpendAccumulator(supplier));
            acc.poCount++;
            acc.totalSpend = acc.totalSpend.add(poAmount);
            acc.receivedValue = acc.receivedValue.add(poReceived);
        }

        final BigDecimal totalAllSpend = overallSpend.setScale(2, RoundingMode.HALF_UP);
        return groups.values().stream()
                .map(acc -> {
                    BigDecimal spend = acc.totalSpend.setScale(2, RoundingMode.HALF_UP);
                    return new SupplierSpendResponse(
                            acc.supplier.getId(),
                            acc.supplier.getSupplierCode(),
                            acc.supplier.getName(),
                            acc.supplier.getStatus(),
                            acc.poCount,
                            spend,
                            acc.receivedValue.setScale(2, RoundingMode.HALF_UP),
                            percentage(spend, totalAllSpend)
                    );
                })
                .sorted(Comparator.comparing(SupplierSpendResponse::totalSpend).reversed()
                        .thenComparing(SupplierSpendResponse::supplierName))
                .toList();
    }

    /**
     * Computes chronological monthly procurement spend and goods receipt value trends.
     */
    @Transactional(readOnly = true)
    public List<MonthlySpendTrendResponse> getMonthlySpendTrends(LocalDate startDate, LocalDate endDate) {
        DateWindow window = toDateWindow(startDate, endDate);
        List<PurchaseOrder> pos = purchaseOrderRepository.findAllForAnalytics(window.from(), window.to());
        List<GoodsReceipt> receipts = goodsReceiptRepository.findAllForAnalytics(window.from(), window.to());
        Map<Long, GoodsReceiptItemAnalyticsProjection> grItemAggs = indexReceiptItemAggregates(window);

        TreeMap<YearMonth, MonthlyAccumulator> timeline = new TreeMap<>();

        for (PurchaseOrder po : pos) {
            if (!isCommittedSpendStatus(po.getStatus())) {
                continue;
            }
            YearMonth ym = toYearMonth(po.getCreatedAt());
            MonthlyAccumulator acc = timeline.computeIfAbsent(ym, k -> new MonthlyAccumulator());
            acc.poCount++;
            acc.totalSpend = acc.totalSpend.add(safeAmount(po.getTotalAmount()));
        }

        for (GoodsReceipt gr : receipts) {
            YearMonth ym = toYearMonth(gr.getReceivedAt());
            MonthlyAccumulator acc = timeline.computeIfAbsent(ym, k -> new MonthlyAccumulator());
            acc.goodsReceiptCount++;
            GoodsReceiptItemAnalyticsProjection agg = grItemAggs.get(gr.getId());
            if (agg != null) {
                acc.receivedValue = acc.receivedValue.add(safeAmount(agg.getTotalReceivedValue()));
            }
        }

        List<MonthlySpendTrendResponse> result = new ArrayList<>(timeline.size());
        for (Map.Entry<YearMonth, MonthlyAccumulator> entry : timeline.entrySet()) {
            YearMonth ym = entry.getKey();
            MonthlyAccumulator acc = entry.getValue();
            result.add(new MonthlySpendTrendResponse(
                    ym.getYear(),
                    ym.getMonthValue(),
                    ym.toString(),
                    acc.poCount,
                    acc.totalSpend.setScale(2, RoundingMode.HALF_UP),
                    acc.goodsReceiptCount,
                    acc.receivedValue.setScale(2, RoundingMode.HALF_UP)
            ));
        }
        return result;
    }

    /**
     * Computes supplier performance comparisons combining ratings, measured/configured
     * on-time delivery percentage, PO volumes, fulfillment rate, and receipt quality rate.
     */
    @Transactional(readOnly = true)
    public List<SupplierPerformanceResponse> getSupplierPerformance(
            LocalDate startDate,
            LocalDate endDate,
            SupplierStatus statusFilter
    ) {
        DateWindow window = toDateWindow(startDate, endDate);
        List<Supplier> suppliers = statusFilter != null
                ? supplierRepository.findByStatusOrderByNameAsc(statusFilter)
                : supplierRepository.findAllByOrderByNameAsc();
        if (suppliers.isEmpty()) {
            return List.of();
        }

        List<PurchaseOrder> pos = purchaseOrderRepository.findAllForAnalytics(window.from(), window.to());
        Map<Long, POItemAnalyticsProjection> poItemAggs = indexPoItemAggregates(window);
        List<GoodsReceipt> receipts = goodsReceiptRepository.findAllForAnalytics(window.from(), window.to());
        Map<Long, GoodsReceiptItemAnalyticsProjection> grItemAggs = indexReceiptItemAggregates(window);

        Map<Long, List<PurchaseOrder>> posBySupplier = new HashMap<>();
        for (PurchaseOrder po : pos) {
            posBySupplier.computeIfAbsent(po.getSupplier().getId(), k -> new ArrayList<>()).add(po);
        }

        Map<Long, List<GoodsReceipt>> receiptsByPo = new HashMap<>();
        Map<Long, List<GoodsReceipt>> receiptsBySupplier = new HashMap<>();
        for (GoodsReceipt gr : receipts) {
            Long poId = gr.getPurchaseOrder().getId();
            Long supId = gr.getPurchaseOrder().getSupplier().getId();
            receiptsByPo.computeIfAbsent(poId, k -> new ArrayList<>()).add(gr);
            receiptsBySupplier.computeIfAbsent(supId, k -> new ArrayList<>()).add(gr);
        }

        List<SupplierPerformanceResponse> responses = new ArrayList<>(suppliers.size());
        for (Supplier supplier : suppliers) {
            List<PurchaseOrder> supPos = posBySupplier.getOrDefault(supplier.getId(), List.of());
            List<GoodsReceipt> supReceipts = receiptsBySupplier.getOrDefault(supplier.getId(), List.of());

            long totalPos = supPos.size();
            long pendingPos = 0;
            long completedPos = 0;
            long cancelledPos = 0;
            BigDecimal totalSpend = ZERO_AMOUNT;
            long orderedUnits = 0;
            long receivedUnits = 0;
            long evaluatedDeliveries = 0;
            long onTimeDeliveries = 0;

            for (PurchaseOrder po : supPos) {
                POStatus status = po.getStatus();
                if (status == POStatus.CANCELLED) {
                    cancelledPos++;
                    continue;
                }
                if (isCompletedStatus(status)) {
                    completedPos++;
                } else {
                    pendingPos++;
                }

                if (isCommittedSpendStatus(status)) {
                    totalSpend = totalSpend.add(safeAmount(po.getTotalAmount()));
                    POItemAnalyticsProjection itemAgg = poItemAggs.get(po.getId());
                    if (itemAgg != null) {
                        orderedUnits += safeLong(itemAgg.getTotalOrderedQuantity());
                        receivedUnits += safeLong(itemAgg.getTotalReceivedQuantity());
                    }

                    List<GoodsReceipt> poReceipts = receiptsByPo.getOrDefault(po.getId(), List.of());
                    if (po.getExpectedDeliveryDate() != null && !poReceipts.isEmpty()) {
                        evaluatedDeliveries++;
                        LocalDate latestReceiptDate = poReceipts.stream()
                                .map(GoodsReceipt::getReceivedAt)
                                .filter(Objects::nonNull)
                                .max(Instant::compareTo)
                                .map(instant -> instant.atZone(ZoneOffset.UTC).toLocalDate())
                                .orElse(null);
                        if (latestReceiptDate != null && !latestReceiptDate.isAfter(po.getExpectedDeliveryDate())) {
                            onTimeDeliveries++;
                        }
                    }
                }
            }

            long acceptedUnits = 0;
            long rejectedUnits = 0;
            for (GoodsReceipt gr : supReceipts) {
                GoodsReceiptItemAnalyticsProjection grAgg = grItemAggs.get(gr.getId());
                if (grAgg != null) {
                    acceptedUnits += safeLong(grAgg.getTotalAcceptedQuantity());
                    rejectedUnits += safeLong(grAgg.getTotalRejectedQuantity());
                }
            }

            BigDecimal configuredOtd = safeAmount(supplier.getOnTimeDeliveryRate());
            BigDecimal measuredOtd = evaluatedDeliveries > 0
                    ? percentage(onTimeDeliveries, evaluatedDeliveries)
                    : null;
            BigDecimal effectiveOtd = measuredOtd != null ? measuredOtd : configuredOtd;

            responses.add(new SupplierPerformanceResponse(
                    supplier.getId(),
                    supplier.getSupplierCode(),
                    supplier.getName(),
                    supplier.getStatus(),
                    supplier.isComplianceVerified(),
                    safeAmount(supplier.getRating()),
                    effectiveOtd,
                    configuredOtd,
                    measuredOtd,
                    evaluatedDeliveries,
                    onTimeDeliveries,
                    totalPos,
                    pendingPos,
                    completedPos,
                    cancelledPos,
                    totalSpend.setScale(2, RoundingMode.HALF_UP),
                    orderedUnits,
                    receivedUnits,
                    percentage(receivedUnits, orderedUnits),
                    supReceipts.size(),
                    acceptedUnits,
                    rejectedUnits,
                    percentage(acceptedUnits, acceptedUnits + rejectedUnits)
            ));
        }

        responses.sort(Comparator.comparing(SupplierPerformanceResponse::totalSpend).reversed()
                .thenComparing(SupplierPerformanceResponse::rating, Comparator.reverseOrder())
                .thenComparing(SupplierPerformanceResponse::supplierName));
        return responses;
    }

    /**
     * Computes detailed purchase order status counts/values and goods receipt fulfillment
     * and quality inspection metrics.
     */
    @Transactional(readOnly = true)
    public OrderAndReceiptStatsResponse getOrderAndReceiptStats(LocalDate startDate, LocalDate endDate) {
        DateWindow window = toDateWindow(startDate, endDate);
        List<PurchaseOrder> pos = purchaseOrderRepository.findAllForAnalytics(window.from(), window.to());
        Map<Long, POItemAnalyticsProjection> poItemAggs = indexPoItemAggregates(window);
        List<GoodsReceipt> receipts = goodsReceiptRepository.findAllForAnalytics(window.from(), window.to());
        Map<Long, GoodsReceiptItemAnalyticsProjection> grItemAggs = indexReceiptItemAggregates(window);

        Map<POStatus, Long> poStatusBreakdown = new EnumMap<>(POStatus.class);
        for (POStatus s : POStatus.values()) {
            poStatusBreakdown.put(s, 0L);
        }

        long pendingPos = 0;
        long completedPos = 0;
        long cancelledPos = 0;
        long committedPos = 0;
        BigDecimal totalCommittedSpend = ZERO_AMOUNT;
        BigDecimal pendingOrderValue = ZERO_AMOUNT;
        BigDecimal completedOrderValue = ZERO_AMOUNT;
        long totalUnitsOrdered = 0;
        long totalUnitsReceived = 0;

        for (PurchaseOrder po : pos) {
            POStatus status = po.getStatus();
            poStatusBreakdown.merge(status, 1L, Long::sum);

            BigDecimal poAmount = safeAmount(po.getTotalAmount());
            if (status == POStatus.CANCELLED) {
                cancelledPos++;
            } else if (status == POStatus.DRAFT) {
                pendingPos++;
            } else {
                committedPos++;
                totalCommittedSpend = totalCommittedSpend.add(poAmount);
                POItemAnalyticsProjection itemAgg = poItemAggs.get(po.getId());
                if (itemAgg != null) {
                    totalUnitsOrdered += safeLong(itemAgg.getTotalOrderedQuantity());
                    totalUnitsReceived += safeLong(itemAgg.getTotalReceivedQuantity());
                }
                if (isCompletedStatus(status)) {
                    completedPos++;
                    completedOrderValue = completedOrderValue.add(poAmount);
                } else {
                    pendingPos++;
                    pendingOrderValue = pendingOrderValue.add(poAmount);
                }
            }
        }

        Map<GoodsReceiptStatus, Long> receiptStatusBreakdown = new EnumMap<>(GoodsReceiptStatus.class);
        for (GoodsReceiptStatus s : GoodsReceiptStatus.values()) {
            receiptStatusBreakdown.put(s, 0L);
        }

        long totalUnitsAccepted = 0;
        long totalUnitsRejected = 0;
        BigDecimal totalReceivedValue = ZERO_AMOUNT;

        for (GoodsReceipt gr : receipts) {
            receiptStatusBreakdown.merge(gr.getStatus(), 1L, Long::sum);
            GoodsReceiptItemAnalyticsProjection agg = grItemAggs.get(gr.getId());
            if (agg != null) {
                totalUnitsAccepted += safeLong(agg.getTotalAcceptedQuantity());
                totalUnitsRejected += safeLong(agg.getTotalRejectedQuantity());
                totalReceivedValue = totalReceivedValue.add(safeAmount(agg.getTotalReceivedValue()));
            }
        }

        totalCommittedSpend = totalCommittedSpend.setScale(2, RoundingMode.HALF_UP);
        BigDecimal avgOrderValue = committedPos > 0
                ? totalCommittedSpend.divide(BigDecimal.valueOf(committedPos), 2, RoundingMode.HALF_UP)
                : ZERO_AMOUNT;
        long totalUnitsPending = Math.max(0L, totalUnitsOrdered - totalUnitsReceived);
        long discrepancyCount = receiptStatusBreakdown.getOrDefault(GoodsReceiptStatus.DISCREPANCY, 0L);

        return new OrderAndReceiptStatsResponse(
                startDate,
                endDate,
                pos.size(),
                pendingPos,
                completedPos,
                cancelledPos,
                poStatusBreakdown,
                totalCommittedSpend,
                pendingOrderValue.setScale(2, RoundingMode.HALF_UP),
                completedOrderValue.setScale(2, RoundingMode.HALF_UP),
                avgOrderValue,
                receipts.size(),
                receiptStatusBreakdown,
                totalUnitsOrdered,
                totalUnitsReceived,
                totalUnitsPending,
                totalUnitsAccepted,
                totalUnitsRejected,
                totalReceivedValue.setScale(2, RoundingMode.HALF_UP),
                percentage(totalUnitsReceived, totalUnitsOrdered),
                percentage(totalUnitsAccepted, totalUnitsAccepted + totalUnitsRejected),
                percentage(discrepancyCount, receipts.size())
        );
    }

    private Map<Long, POItemAnalyticsProjection> indexPoItemAggregates(DateWindow window) {
        List<POItemAnalyticsProjection> aggs =
                purchaseOrderRepository.aggregateItemsForAnalytics(window.from(), window.to());
        if (aggs == null || aggs.isEmpty()) {
            return Map.of();
        }
        Map<Long, POItemAnalyticsProjection> byPoId = new HashMap<>(aggs.size());
        for (POItemAnalyticsProjection agg : aggs) {
            byPoId.put(agg.getPurchaseOrderId(), agg);
        }
        return byPoId;
    }

    private Map<Long, GoodsReceiptItemAnalyticsProjection> indexReceiptItemAggregates(DateWindow window) {
        List<GoodsReceiptItemAnalyticsProjection> aggs =
                goodsReceiptRepository.aggregateItemsForAnalytics(window.from(), window.to());
        if (aggs == null || aggs.isEmpty()) {
            return Map.of();
        }
        Map<Long, GoodsReceiptItemAnalyticsProjection> byGrId = new HashMap<>(aggs.size());
        for (GoodsReceiptItemAnalyticsProjection agg : aggs) {
            byGrId.put(agg.getGoodsReceiptId(), agg);
        }
        return byGrId;
    }

    private DateWindow toDateWindow(LocalDate startDate, LocalDate endDate) {
        if (startDate != null && endDate != null && startDate.isAfter(endDate)) {
            throw new BusinessRuleException("startDate (" + startDate + ") cannot be after endDate (" + endDate + ")");
        }
        Instant from = startDate != null ? startDate.atStartOfDay(ZoneOffset.UTC).toInstant() : null;
        Instant to = endDate != null ? endDate.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant() : null;
        return new DateWindow(from, to);
    }

    private boolean isCommittedSpendStatus(POStatus status) {
        return status != POStatus.DRAFT && status != POStatus.CANCELLED;
    }

    private boolean isCompletedStatus(POStatus status) {
        return status == POStatus.RECEIVED || status == POStatus.CLOSED;
    }

    private YearMonth toYearMonth(Instant instant) {
        Instant effective = instant != null ? instant : Instant.now();
        return YearMonth.from(effective.atZone(ZoneOffset.UTC));
    }

    private BigDecimal safeAmount(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }

    private long safeLong(Long value) {
        return value != null ? value : 0L;
    }

    private BigDecimal percentage(long numerator, long denominator) {
        if (denominator <= 0L || numerator <= 0L) {
            return ZERO_AMOUNT;
        }
        return BigDecimal.valueOf(numerator)
                .multiply(HUNDRED)
                .divide(BigDecimal.valueOf(denominator), 2, RoundingMode.HALF_UP);
    }

    private BigDecimal percentage(BigDecimal numerator, BigDecimal denominator) {
        if (denominator == null || denominator.compareTo(BigDecimal.ZERO) <= 0
                || numerator == null || numerator.compareTo(BigDecimal.ZERO) <= 0) {
            return ZERO_AMOUNT;
        }
        return numerator.multiply(HUNDRED).divide(denominator, 2, RoundingMode.HALF_UP);
    }

    private record DateWindow(Instant from, Instant to) {
    }

    private static final class DepartmentAccumulator {
        private final Department department;
        private long poCount;
        private BigDecimal totalSpend = BigDecimal.ZERO;
        private BigDecimal receivedValue = BigDecimal.ZERO;

        private DepartmentAccumulator(Department department) {
            this.department = department;
        }
    }

    private static final class CategoryAccumulator {
        private final Long categoryId;
        private final String categoryCode;
        private final String categoryName;
        private long poCount;
        private BigDecimal totalSpend = BigDecimal.ZERO;
        private BigDecimal receivedValue = BigDecimal.ZERO;

        private CategoryAccumulator(Long categoryId, String categoryCode, String categoryName) {
            this.categoryId = categoryId;
            this.categoryCode = categoryCode;
            this.categoryName = categoryName;
        }
    }

    private static final class SupplierSpendAccumulator {
        private final Supplier supplier;
        private long poCount;
        private BigDecimal totalSpend = BigDecimal.ZERO;
        private BigDecimal receivedValue = BigDecimal.ZERO;

        private SupplierSpendAccumulator(Supplier supplier) {
            this.supplier = supplier;
        }
    }

    private static final class MonthlyAccumulator {
        private long poCount;
        private BigDecimal totalSpend = BigDecimal.ZERO;
        private long goodsReceiptCount;
        private BigDecimal receivedValue = BigDecimal.ZERO;
    }
}
