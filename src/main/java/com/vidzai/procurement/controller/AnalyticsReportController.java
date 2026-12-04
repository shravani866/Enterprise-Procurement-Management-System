package com.vidzai.procurement.controller;

import com.vidzai.procurement.dto.CategorySpendResponse;
import com.vidzai.procurement.dto.DepartmentSpendResponse;
import com.vidzai.procurement.dto.MonthlySpendTrendResponse;
import com.vidzai.procurement.dto.OrderAndReceiptStatsResponse;
import com.vidzai.procurement.dto.ProcurementKpiSummaryResponse;
import com.vidzai.procurement.dto.SupplierPerformanceResponse;
import com.vidzai.procurement.dto.SupplierSpendResponse;
import com.vidzai.procurement.entity.enums.SupplierStatus;
import com.vidzai.procurement.service.ProcurementAnalyticsService;
import com.vidzai.procurement.service.ReportExportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT_MANAGER', 'AUDITOR')")
@Tag(name = "Procurement Analytics", description = "Real-time procurement spend, trend, order/receipt, supplier performance analytics, and Excel/PDF exports")
public class AnalyticsReportController {

    private static final MediaType XLSX_MEDIA_TYPE = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final ProcurementAnalyticsService analyticsService;
    private final ReportExportService reportExportService;

    public AnalyticsReportController(
            ProcurementAnalyticsService analyticsService,
            ReportExportService reportExportService
    ) {
        this.analyticsService = analyticsService;
        this.reportExportService = reportExportService;
    }

    @GetMapping("/api/v1/analytics/summary")
    @Operation(summary = "Retrieve headline procurement KPIs and fulfillment metrics")
    public ResponseEntity<ProcurementKpiSummaryResponse> getKpiSummary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate
    ) {
        return ResponseEntity.ok(analyticsService.getKpiSummary(startDate, endDate));
    }

    @GetMapping("/api/v1/analytics/spend/departments")
    @Operation(summary = "Retrieve committed procurement spending grouped by department")
    public ResponseEntity<List<DepartmentSpendResponse>> getSpendByDepartment(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate
    ) {
        return ResponseEntity.ok(analyticsService.getSpendByDepartment(startDate, endDate));
    }

    @GetMapping("/api/v1/analytics/spend/categories")
    @Operation(summary = "Retrieve committed procurement spending grouped by procurement category")
    public ResponseEntity<List<CategorySpendResponse>> getSpendByCategory(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate
    ) {
        return ResponseEntity.ok(analyticsService.getSpendByCategory(startDate, endDate));
    }

    @GetMapping("/api/v1/analytics/spend/suppliers")
    @Operation(summary = "Retrieve committed procurement spending grouped by supplier")
    public ResponseEntity<List<SupplierSpendResponse>> getSpendBySupplier(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate
    ) {
        return ResponseEntity.ok(analyticsService.getSpendBySupplier(startDate, endDate));
    }

    @GetMapping("/api/v1/analytics/spend/monthly-trends")
    @Operation(summary = "Retrieve chronological monthly spending and goods receipt value trends")
    public ResponseEntity<List<MonthlySpendTrendResponse>> getMonthlySpendTrends(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate
    ) {
        return ResponseEntity.ok(analyticsService.getMonthlySpendTrends(startDate, endDate));
    }

    @GetMapping("/api/v1/analytics/suppliers/performance")
    @Operation(summary = "Retrieve supplier performance comparison metrics")
    public ResponseEntity<List<SupplierPerformanceResponse>> getSupplierPerformance(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) SupplierStatus status
    ) {
        return ResponseEntity.ok(analyticsService.getSupplierPerformance(startDate, endDate, status));
    }

    @GetMapping("/api/v1/analytics/orders-receipts/stats")
    @Operation(summary = "Retrieve purchase order status distribution and goods receipt fulfillment statistics")
    public ResponseEntity<OrderAndReceiptStatsResponse> getOrderAndReceiptStats(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate
    ) {
        return ResponseEntity.ok(analyticsService.getOrderAndReceiptStats(startDate, endDate));
    }

    @GetMapping("/api/v1/reports/procurement.xlsx")
    @Operation(summary = "Download multi-sheet Excel procurement analytics report (.xlsx)")
    public ResponseEntity<byte[]> downloadProcurementExcel(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate
    ) {
        byte[] bytes = reportExportService.exportProcurementExcel(startDate, endDate);
        String filename = buildReportFilename("xlsx", startDate, endDate);
        return ResponseEntity.ok()
                .contentType(XLSX_MEDIA_TYPE)
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(filename).build().toString())
                .contentLength(bytes.length)
                .body(bytes);
    }

    @GetMapping("/api/v1/reports/procurement.pdf")
    @Operation(summary = "Download paginated PDF procurement analytics report (.pdf)")
    public ResponseEntity<byte[]> downloadProcurementPdf(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate
    ) {
        byte[] bytes = reportExportService.exportProcurementPdf(startDate, endDate);
        String filename = buildReportFilename("pdf", startDate, endDate);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(filename).build().toString())
                .contentLength(bytes.length)
                .body(bytes);
    }

    private String buildReportFilename(String extension, LocalDate startDate, LocalDate endDate) {
        if (startDate != null && endDate != null) {
            return "procurement-report-" + startDate + "-to-" + endDate + "." + extension;
        }
        if (startDate != null) {
            return "procurement-report-from-" + startDate + "." + extension;
        }
        if (endDate != null) {
            return "procurement-report-until-" + endDate + "." + extension;
        }
        return "procurement-report." + extension;
    }
}
