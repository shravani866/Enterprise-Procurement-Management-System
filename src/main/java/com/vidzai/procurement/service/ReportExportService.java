package com.vidzai.procurement.service;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.ColumnText;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfPageEventHelper;
import com.lowagie.text.pdf.PdfTemplate;
import com.lowagie.text.pdf.PdfWriter;
import com.vidzai.procurement.dto.CategorySpendResponse;
import com.vidzai.procurement.dto.DepartmentSpendResponse;
import com.vidzai.procurement.dto.MonthlySpendTrendResponse;
import com.vidzai.procurement.dto.OrderAndReceiptStatsResponse;
import com.vidzai.procurement.dto.ProcurementKpiSummaryResponse;
import com.vidzai.procurement.dto.SupplierPerformanceResponse;
import com.vidzai.procurement.dto.SupplierSpendResponse;
import com.vidzai.procurement.entity.enums.GoodsReceiptStatus;
import com.vidzai.procurement.entity.enums.POStatus;
import com.vidzai.procurement.exception.BusinessRuleException;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormat;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;

/**
 * Generates multi-worksheet Excel (.xlsx) and paginated PDF procurement analytics
 * reports directly in memory from {@link ProcurementAnalyticsService}.
 */
@Service
public class ReportExportService {

    private static final DateTimeFormatter GENERATED_AT_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss 'UTC'").withZone(ZoneOffset.UTC);
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final Color PDF_NAVY = new Color(24, 49, 83);
    private static final Color PDF_ALT_ROW = new Color(244, 247, 251);
    private static final Color PDF_TOTAL_BG = new Color(230, 236, 245);
    private static final Color PDF_BORDER = new Color(203, 213, 225);

    private final ProcurementAnalyticsService analyticsService;

    public ReportExportService(ProcurementAnalyticsService analyticsService) {
        this.analyticsService = analyticsService;
    }

    /**
     * Generates an in-memory Excel (.xlsx) workbook containing KPI summary, department spend,
     * category spend, supplier spend, monthly trends, supplier performance, and PO/receipt stats.
     */
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT_MANAGER', 'AUDITOR')")
    public byte[] exportProcurementExcel(LocalDate startDate, LocalDate endDate) {
        ReportBundle data = loadReportData(startDate, endDate);

        try (XSSFWorkbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ExcelStyles styles = new ExcelStyles(workbook);

            buildKpiSheet(workbook, styles, data);
            buildDepartmentSpendSheet(workbook, styles, data.departmentSpend());
            buildCategorySpendSheet(workbook, styles, data.categorySpend());
            buildSupplierSpendSheet(workbook, styles, data.supplierSpend());
            buildMonthlyTrendsSheet(workbook, styles, data.monthlyTrends());
            buildSupplierPerformanceSheet(workbook, styles, data.supplierPerformance());
            buildOrderAndReceiptStatsSheet(workbook, styles, data.orderAndReceiptStats());

            workbook.write(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new BusinessRuleException("Failed to generate Excel procurement report: " + ex.getMessage());
        }
    }

    /**
     * Generates an in-memory paginated PDF report summarizing procurement KPIs, spending
     * breakdowns, supplier performance, monthly trends, and PO/receipt statistics.
     */
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT_MANAGER', 'AUDITOR')")
    public byte[] exportProcurementPdf(LocalDate startDate, LocalDate endDate) {
        ReportBundle data = loadReportData(startDate, endDate);

        try (ByteArrayOutputStream out = new ByteArrayOutputStream();
             Document document = new Document(PageSize.A4, 32f, 32f, 40f, 42f)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPageEvent(new FooterPageEvent());
            document.open();

            addPdfHeader(document, data);
            addPdfKpiSection(document, data.kpiSummary());
            addPdfDepartmentSection(document, data.departmentSpend());
            addPdfCategorySection(document, data.categorySpend());
            addPdfSupplierPerformanceSection(document, data.supplierPerformance());
            addPdfMonthlyTrendsSection(document, data.monthlyTrends());
            addPdfOrderReceiptStatsSection(document, data.orderAndReceiptStats());

            document.close();
            return out.toByteArray();
        } catch (DocumentException | IOException ex) {
            throw new BusinessRuleException("Failed to generate PDF procurement report: " + ex.getMessage());
        }
    }

    private ReportBundle loadReportData(LocalDate startDate, LocalDate endDate) {
        ProcurementKpiSummaryResponse kpi = analyticsService.getKpiSummary(startDate, endDate);
        List<DepartmentSpendResponse> deptSpend = analyticsService.getSpendByDepartment(startDate, endDate);
        List<CategorySpendResponse> catSpend = analyticsService.getSpendByCategory(startDate, endDate);
        List<SupplierSpendResponse> supSpend = analyticsService.getSpendBySupplier(startDate, endDate);
        List<MonthlySpendTrendResponse> trends = analyticsService.getMonthlySpendTrends(startDate, endDate);
        List<SupplierPerformanceResponse> perf = analyticsService.getSupplierPerformance(startDate, endDate, null);
        OrderAndReceiptStatsResponse stats = analyticsService.getOrderAndReceiptStats(startDate, endDate);
        return new ReportBundle(
                Instant.now(),
                formatPeriod(startDate, endDate),
                kpi,
                deptSpend,
                catSpend,
                supSpend,
                trends,
                perf,
                stats
        );
    }

    private void buildKpiSheet(Workbook wb, ExcelStyles styles, ReportBundle data) {
        Sheet sheet = wb.createSheet("KPI Summary");
        int rowIdx = writeSheetBanner(sheet, styles, "Enterprise Procurement Analytics Report",
                data.generatedAt(), data.periodLabel());

        Row header = sheet.createRow(rowIdx++);
        writeHeaderCells(header, styles.header, "KPI Metric", "Value");

        ProcurementKpiSummaryResponse kpi = data.kpiSummary();
        rowIdx = writeKpiCurrencyRow(sheet, styles, rowIdx, "Total Procurement Spend", kpi.totalSpend());
        rowIdx = writeKpiCurrencyRow(sheet, styles, rowIdx, "Total Received Value", kpi.totalReceivedValue());
        rowIdx = writeKpiCurrencyRow(sheet, styles, rowIdx, "Outstanding Spend", kpi.outstandingSpend());
        rowIdx = writeKpiCurrencyRow(sheet, styles, rowIdx, "Average Purchase Order Value", kpi.averagePoValue());
        rowIdx = writeKpiIntRow(sheet, styles, rowIdx, "Total Purchase Orders", kpi.totalPurchaseOrders());
        rowIdx = writeKpiIntRow(sheet, styles, rowIdx, "Draft Purchase Orders", kpi.draftPurchaseOrders());
        rowIdx = writeKpiIntRow(sheet, styles, rowIdx, "Pending Purchase Orders", kpi.pendingPurchaseOrders());
        rowIdx = writeKpiIntRow(sheet, styles, rowIdx, "Completed Purchase Orders", kpi.completedPurchaseOrders());
        rowIdx = writeKpiIntRow(sheet, styles, rowIdx, "Cancelled Purchase Orders", kpi.cancelledPurchaseOrders());
        rowIdx = writeKpiIntRow(sheet, styles, rowIdx, "Total Goods Receipts", kpi.totalGoodsReceipts());
        rowIdx = writeKpiIntRow(sheet, styles, rowIdx, "Complete Receipts", kpi.completeReceipts());
        rowIdx = writeKpiIntRow(sheet, styles, rowIdx, "Partial Receipts", kpi.partialReceipts());
        rowIdx = writeKpiIntRow(sheet, styles, rowIdx, "Discrepancy Receipts", kpi.discrepancyReceipts());
        rowIdx = writeKpiIntRow(sheet, styles, rowIdx, "Total Units Ordered", kpi.totalUnitsOrdered());
        rowIdx = writeKpiIntRow(sheet, styles, rowIdx, "Total Units Received", kpi.totalUnitsReceived());
        rowIdx = writeKpiIntRow(sheet, styles, rowIdx, "Total Units Accepted", kpi.totalUnitsAccepted());
        rowIdx = writeKpiIntRow(sheet, styles, rowIdx, "Total Units Rejected", kpi.totalUnitsRejected());
        rowIdx = writeKpiPercentRow(sheet, styles, rowIdx, "Fulfillment Rate (%)", kpi.fulfillmentRatePercentage());
        rowIdx = writeKpiPercentRow(sheet, styles, rowIdx, "Quality Acceptance Rate (%)", kpi.qualityAcceptanceRatePercentage());
        writeKpiIntRow(sheet, styles, rowIdx, "Active Suppliers", kpi.activeSuppliers());

        setColumnWidths(sheet, 36, 24);
    }

    private void buildDepartmentSpendSheet(Workbook wb, ExcelStyles styles, List<DepartmentSpendResponse> rows) {
        Sheet sheet = wb.createSheet("Department Spend");
        int rowIdx = 0;
        Row header = sheet.createRow(rowIdx++);
        writeHeaderCells(header, styles.header,
                "Dept Code", "Department Name", "Cost Center", "Annual Budget",
                "PO Count", "Total Spend", "Received Value", "Budget Utilization %", "Share of Spend %");

        if (rows.isEmpty()) {
            writeEmptyRow(sheet, styles, rowIdx, 9);
            setColumnWidths(sheet, 14, 28, 16, 18, 12, 18, 18, 22, 18);
            return;
        }

        BigDecimal totalBudget = BigDecimal.ZERO;
        long totalPos = 0;
        BigDecimal totalSpend = BigDecimal.ZERO;
        BigDecimal totalReceived = BigDecimal.ZERO;

        for (DepartmentSpendResponse item : rows) {
            Row row = sheet.createRow(rowIdx++);
            setTextCell(row, 0, item.departmentCode(), styles.text);
            setTextCell(row, 1, item.departmentName(), styles.text);
            setTextCell(row, 2, item.costCenter(), styles.text);
            setCurrencyCell(row, 3, item.annualBudget(), styles.currency);
            setIntCell(row, 4, item.purchaseOrderCount(), styles.integer);
            setCurrencyCell(row, 5, item.totalSpend(), styles.currency);
            setCurrencyCell(row, 6, item.receivedValue(), styles.currency);
            setPercentCell(row, 7, item.budgetUtilizationPercentage(), styles.percent);
            setPercentCell(row, 8, item.shareOfTotalSpendPercentage(), styles.percent);

            totalBudget = totalBudget.add(item.annualBudget());
            totalPos += item.purchaseOrderCount();
            totalSpend = totalSpend.add(item.totalSpend());
            totalReceived = totalReceived.add(item.receivedValue());
        }

        Row totalRow = sheet.createRow(rowIdx);
        setTextCell(totalRow, 0, "TOTAL", styles.totalText);
        setTextCell(totalRow, 1, "", styles.totalText);
        setTextCell(totalRow, 2, "", styles.totalText);
        setCurrencyCell(totalRow, 3, totalBudget, styles.totalCurrency);
        setIntCell(totalRow, 4, totalPos, styles.totalInteger);
        setCurrencyCell(totalRow, 5, totalSpend, styles.totalCurrency);
        setCurrencyCell(totalRow, 6, totalReceived, styles.totalCurrency);
        setTextCell(totalRow, 7, "", styles.totalText);
        setPercentCell(totalRow, 8, new BigDecimal("100.00"), styles.totalPercent);

        setColumnWidths(sheet, 14, 28, 16, 18, 12, 18, 18, 22, 18);
    }

    private void buildCategorySpendSheet(Workbook wb, ExcelStyles styles, List<CategorySpendResponse> rows) {
        Sheet sheet = wb.createSheet("Category Spend");
        int rowIdx = 0;
        Row header = sheet.createRow(rowIdx++);
        writeHeaderCells(header, styles.header,
                "Category Code", "Category Name", "PO Count", "Total Spend", "Received Value", "Share of Spend %");

        if (rows.isEmpty()) {
            writeEmptyRow(sheet, styles, rowIdx, 6);
            setColumnWidths(sheet, 18, 34, 12, 18, 18, 18);
            return;
        }

        long totalPos = 0;
        BigDecimal totalSpend = BigDecimal.ZERO;
        BigDecimal totalReceived = BigDecimal.ZERO;

        for (CategorySpendResponse item : rows) {
            Row row = sheet.createRow(rowIdx++);
            setTextCell(row, 0, item.categoryCode(), styles.text);
            setTextCell(row, 1, item.categoryName(), styles.text);
            setIntCell(row, 2, item.purchaseOrderCount(), styles.integer);
            setCurrencyCell(row, 3, item.totalSpend(), styles.currency);
            setCurrencyCell(row, 4, item.receivedValue(), styles.currency);
            setPercentCell(row, 5, item.shareOfTotalSpendPercentage(), styles.percent);

            totalPos += item.purchaseOrderCount();
            totalSpend = totalSpend.add(item.totalSpend());
            totalReceived = totalReceived.add(item.receivedValue());
        }

        Row totalRow = sheet.createRow(rowIdx);
        setTextCell(totalRow, 0, "TOTAL", styles.totalText);
        setTextCell(totalRow, 1, "", styles.totalText);
        setIntCell(totalRow, 2, totalPos, styles.totalInteger);
        setCurrencyCell(totalRow, 3, totalSpend, styles.totalCurrency);
        setCurrencyCell(totalRow, 4, totalReceived, styles.totalCurrency);
        setPercentCell(totalRow, 5, new BigDecimal("100.00"), styles.totalPercent);

        setColumnWidths(sheet, 18, 34, 12, 18, 18, 18);
    }

    private void buildSupplierSpendSheet(Workbook wb, ExcelStyles styles, List<SupplierSpendResponse> rows) {
        Sheet sheet = wb.createSheet("Supplier Spend");
        int rowIdx = 0;
        Row header = sheet.createRow(rowIdx++);
        writeHeaderCells(header, styles.header,
                "Supplier Code", "Supplier Name", "Status", "PO Count",
                "Total Spend", "Received Value", "Share of Spend %");

        if (rows.isEmpty()) {
            writeEmptyRow(sheet, styles, rowIdx, 7);
            setColumnWidths(sheet, 16, 30, 18, 12, 18, 18, 18);
            return;
        }

        long totalPos = 0;
        BigDecimal totalSpend = BigDecimal.ZERO;
        BigDecimal totalReceived = BigDecimal.ZERO;

        for (SupplierSpendResponse item : rows) {
            Row row = sheet.createRow(rowIdx++);
            setTextCell(row, 0, item.supplierCode(), styles.text);
            setTextCell(row, 1, item.supplierName(), styles.text);
            setTextCell(row, 2, item.supplierStatus().name(), styles.text);
            setIntCell(row, 3, item.purchaseOrderCount(), styles.integer);
            setCurrencyCell(row, 4, item.totalSpend(), styles.currency);
            setCurrencyCell(row, 5, item.receivedValue(), styles.currency);
            setPercentCell(row, 6, item.shareOfTotalSpendPercentage(), styles.percent);

            totalPos += item.purchaseOrderCount();
            totalSpend = totalSpend.add(item.totalSpend());
            totalReceived = totalReceived.add(item.receivedValue());
        }

        Row totalRow = sheet.createRow(rowIdx);
        setTextCell(totalRow, 0, "TOTAL", styles.totalText);
        setTextCell(totalRow, 1, "", styles.totalText);
        setTextCell(totalRow, 2, "", styles.totalText);
        setIntCell(totalRow, 3, totalPos, styles.totalInteger);
        setCurrencyCell(totalRow, 4, totalSpend, styles.totalCurrency);
        setCurrencyCell(totalRow, 5, totalReceived, styles.totalCurrency);
        setPercentCell(totalRow, 6, new BigDecimal("100.00"), styles.totalPercent);

        setColumnWidths(sheet, 16, 30, 18, 12, 18, 18, 18);
    }

    private void buildMonthlyTrendsSheet(Workbook wb, ExcelStyles styles, List<MonthlySpendTrendResponse> rows) {
        Sheet sheet = wb.createSheet("Monthly Trends");
        int rowIdx = 0;
        Row header = sheet.createRow(rowIdx++);
        writeHeaderCells(header, styles.header,
                "Year-Month", "Year", "Month", "PO Count", "Total Spend", "Goods Receipts", "Received Value");

        if (rows.isEmpty()) {
            writeEmptyRow(sheet, styles, rowIdx, 7);
            setColumnWidths(sheet, 14, 10, 10, 12, 18, 16, 18);
            return;
        }

        long totalPos = 0;
        BigDecimal totalSpend = BigDecimal.ZERO;
        long totalReceipts = 0;
        BigDecimal totalReceived = BigDecimal.ZERO;

        for (MonthlySpendTrendResponse item : rows) {
            Row row = sheet.createRow(rowIdx++);
            setTextCell(row, 0, item.yearMonth(), styles.text);
            setIntCell(row, 1, item.year(), styles.integer);
            setIntCell(row, 2, item.month(), styles.integer);
            setIntCell(row, 3, item.purchaseOrderCount(), styles.integer);
            setCurrencyCell(row, 4, item.totalSpend(), styles.currency);
            setIntCell(row, 5, item.goodsReceiptCount(), styles.integer);
            setCurrencyCell(row, 6, item.receivedValue(), styles.currency);

            totalPos += item.purchaseOrderCount();
            totalSpend = totalSpend.add(item.totalSpend());
            totalReceipts += item.goodsReceiptCount();
            totalReceived = totalReceived.add(item.receivedValue());
        }

        Row totalRow = sheet.createRow(rowIdx);
        setTextCell(totalRow, 0, "TOTAL", styles.totalText);
        setTextCell(totalRow, 1, "", styles.totalText);
        setTextCell(totalRow, 2, "", styles.totalText);
        setIntCell(totalRow, 3, totalPos, styles.totalInteger);
        setCurrencyCell(totalRow, 4, totalSpend, styles.totalCurrency);
        setIntCell(totalRow, 5, totalReceipts, styles.totalInteger);
        setCurrencyCell(totalRow, 6, totalReceived, styles.totalCurrency);

        setColumnWidths(sheet, 14, 10, 10, 12, 18, 16, 18);
    }

    private void buildSupplierPerformanceSheet(Workbook wb, ExcelStyles styles, List<SupplierPerformanceResponse> rows) {
        Sheet sheet = wb.createSheet("Supplier Performance");
        int rowIdx = 0;
        Row header = sheet.createRow(rowIdx++);
        writeHeaderCells(header, styles.header,
                "Supplier Code", "Supplier Name", "Status", "Compliance Verified", "Rating",
                "On-Time Delivery %", "Total POs", "Pending POs", "Completed POs", "Cancelled POs",
                "Total Spend", "Ordered Units", "Received Units", "Fulfillment %",
                "Receipts", "Accepted Units", "Rejected Units", "Quality Acceptance %");

        if (rows.isEmpty()) {
            writeEmptyRow(sheet, styles, rowIdx, 18);
            setColumnWidths(sheet, 16, 28, 18, 20, 10, 20, 12, 12, 14, 14, 18, 14, 14, 15, 12, 15, 15, 22);
            return;
        }

        for (SupplierPerformanceResponse item : rows) {
            Row row = sheet.createRow(rowIdx++);
            setTextCell(row, 0, item.supplierCode(), styles.text);
            setTextCell(row, 1, item.supplierName(), styles.text);
            setTextCell(row, 2, item.status().name(), styles.text);
            setTextCell(row, 3, item.complianceVerified() ? "Yes" : "No", styles.text);
            setDecimalCell(row, 4, item.rating(), styles.decimal);
            setPercentCell(row, 5, item.onTimeDeliveryPercentage(), styles.percent);
            setIntCell(row, 6, item.totalPurchaseOrders(), styles.integer);
            setIntCell(row, 7, item.pendingPurchaseOrders(), styles.integer);
            setIntCell(row, 8, item.completedPurchaseOrders(), styles.integer);
            setIntCell(row, 9, item.cancelledPurchaseOrders(), styles.integer);
            setCurrencyCell(row, 10, item.totalSpend(), styles.currency);
            setIntCell(row, 11, item.totalOrderedUnits(), styles.integer);
            setIntCell(row, 12, item.totalReceivedUnits(), styles.integer);
            setPercentCell(row, 13, item.fulfillmentRatePercentage(), styles.percent);
            setIntCell(row, 14, item.totalGoodsReceipts(), styles.integer);
            setIntCell(row, 15, item.acceptedUnits(), styles.integer);
            setIntCell(row, 16, item.rejectedUnits(), styles.integer);
            setPercentCell(row, 17, item.qualityAcceptanceRatePercentage(), styles.percent);
        }

        setColumnWidths(sheet, 16, 28, 18, 20, 10, 20, 12, 12, 14, 14, 18, 14, 14, 15, 12, 15, 15, 22);
    }

    private void buildOrderAndReceiptStatsSheet(Workbook wb, ExcelStyles styles, OrderAndReceiptStatsResponse stats) {
        Sheet sheet = wb.createSheet("Order & Receipt Stats");
        int rowIdx = 0;

        Row poHeader = sheet.createRow(rowIdx++);
        writeHeaderCells(poHeader, styles.header, "Purchase Order Statistics", "Value");
        rowIdx = writeKpiIntRow(sheet, styles, rowIdx, "Total Purchase Orders", stats.totalPurchaseOrders());
        rowIdx = writeKpiIntRow(sheet, styles, rowIdx, "Pending Purchase Orders", stats.pendingPurchaseOrders());
        rowIdx = writeKpiIntRow(sheet, styles, rowIdx, "Completed Purchase Orders", stats.completedPurchaseOrders());
        rowIdx = writeKpiIntRow(sheet, styles, rowIdx, "Cancelled Purchase Orders", stats.cancelledPurchaseOrders());
        rowIdx = writeKpiCurrencyRow(sheet, styles, rowIdx, "Total Committed Spend", stats.totalCommittedSpend());
        rowIdx = writeKpiCurrencyRow(sheet, styles, rowIdx, "Pending Order Value", stats.pendingOrderValue());
        rowIdx = writeKpiCurrencyRow(sheet, styles, rowIdx, "Completed Order Value", stats.completedOrderValue());
        rowIdx = writeKpiCurrencyRow(sheet, styles, rowIdx, "Average Order Value", stats.averageOrderValue());

        rowIdx++;
        Row poStatusHeader = sheet.createRow(rowIdx++);
        writeHeaderCells(poStatusHeader, styles.header, "PO Status", "Order Count");
        for (Map.Entry<POStatus, Long> entry : stats.poStatusBreakdown().entrySet()) {
            rowIdx = writeKpiIntRow(sheet, styles, rowIdx, entry.getKey().name(), entry.getValue());
        }

        rowIdx++;
        Row grHeader = sheet.createRow(rowIdx++);
        writeHeaderCells(grHeader, styles.header, "Goods Receipt & Fulfillment Statistics", "Value");
        rowIdx = writeKpiIntRow(sheet, styles, rowIdx, "Total Goods Receipts", stats.totalGoodsReceipts());
        rowIdx = writeKpiIntRow(sheet, styles, rowIdx, "Total Units Ordered", stats.totalUnitsOrdered());
        rowIdx = writeKpiIntRow(sheet, styles, rowIdx, "Total Units Received", stats.totalUnitsReceived());
        rowIdx = writeKpiIntRow(sheet, styles, rowIdx, "Total Units Pending", stats.totalUnitsPending());
        rowIdx = writeKpiIntRow(sheet, styles, rowIdx, "Total Units Accepted", stats.totalUnitsAccepted());
        rowIdx = writeKpiIntRow(sheet, styles, rowIdx, "Total Units Rejected", stats.totalUnitsRejected());
        rowIdx = writeKpiCurrencyRow(sheet, styles, rowIdx, "Total Received Value", stats.totalReceivedValue());
        rowIdx = writeKpiPercentRow(sheet, styles, rowIdx, "Fulfillment Rate (%)", stats.fulfillmentRatePercentage());
        rowIdx = writeKpiPercentRow(sheet, styles, rowIdx, "Quality Acceptance Rate (%)", stats.qualityAcceptanceRatePercentage());
        rowIdx = writeKpiPercentRow(sheet, styles, rowIdx, "Receipt Discrepancy Rate (%)", stats.discrepancyRatePercentage());

        rowIdx++;
        Row grStatusHeader = sheet.createRow(rowIdx++);
        writeHeaderCells(grStatusHeader, styles.header, "Receipt Status", "Receipt Count");
        for (Map.Entry<GoodsReceiptStatus, Long> entry : stats.receiptStatusBreakdown().entrySet()) {
            rowIdx = writeKpiIntRow(sheet, styles, rowIdx, entry.getKey().name(), entry.getValue());
        }

        setColumnWidths(sheet, 38, 24);
    }

    private void addPdfHeader(Document doc, ReportBundle data) throws DocumentException {
        Font titleFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16, PDF_NAVY);
        Font metaFont = FontFactory.getFont(FontFactory.HELVETICA, 9, Color.DARK_GRAY);

        Paragraph title = new Paragraph("Enterprise Procurement Analytics Report", titleFont);
        title.setSpacingAfter(4f);
        doc.add(title);

        Paragraph meta = new Paragraph(
                "Generated: " + GENERATED_AT_FORMAT.format(data.generatedAt())
                        + "    |    Reporting Period: " + data.periodLabel(),
                metaFont
        );
        meta.setSpacingAfter(12f);
        doc.add(meta);
    }

    private void addPdfKpiSection(Document doc, ProcurementKpiSummaryResponse kpi) throws DocumentException {
        addPdfSectionTitle(doc, "1. Procurement KPI Summary");
        PdfPTable table = createPdfTable(new float[]{2.5f, 1.5f, 2.5f, 1.5f});
        addPdfHeaderCells(table, "Metric", "Value", "Metric", "Value");

        addPdfKeyValuePairRow(table, "Total Procurement Spend", formatCurrency(kpi.totalSpend()),
                "Total Purchase Orders", String.valueOf(kpi.totalPurchaseOrders()), false);
        addPdfKeyValuePairRow(table, "Total Received Value", formatCurrency(kpi.totalReceivedValue()),
                "Pending Purchase Orders", String.valueOf(kpi.pendingPurchaseOrders()), true);
        addPdfKeyValuePairRow(table, "Outstanding Spend", formatCurrency(kpi.outstandingSpend()),
                "Completed Purchase Orders", String.valueOf(kpi.completedPurchaseOrders()), false);
        addPdfKeyValuePairRow(table, "Average PO Value", formatCurrency(kpi.averagePoValue()),
                "Cancelled Purchase Orders", String.valueOf(kpi.cancelledPurchaseOrders()), true);
        addPdfKeyValuePairRow(table, "Fulfillment Rate", formatPercent(kpi.fulfillmentRatePercentage()),
                "Total Goods Receipts", String.valueOf(kpi.totalGoodsReceipts()), false);
        addPdfKeyValuePairRow(table, "Quality Acceptance Rate", formatPercent(kpi.qualityAcceptanceRatePercentage()),
                "Active Suppliers", String.valueOf(kpi.activeSuppliers()), true);

        doc.add(table);
    }

    private void addPdfDepartmentSection(Document doc, List<DepartmentSpendResponse> rows) throws DocumentException {
        addPdfSectionTitle(doc, "2. Department-Wise Spending");
        PdfPTable table = createPdfTable(new float[]{1.2f, 2.4f, 0.9f, 1.6f, 1.6f, 1.3f});
        addPdfHeaderCells(table, "Code", "Department", "POs", "Total Spend", "Annual Budget", "Utilization %");

        if (rows.isEmpty()) {
            addPdfEmptyMessageRow(table, 6);
            doc.add(table);
            return;
        }

        BigDecimal sumSpend = BigDecimal.ZERO;
        long sumPos = 0;
        for (int i = 0; i < rows.size(); i++) {
            DepartmentSpendResponse r = rows.get(i);
            boolean shaded = i % 2 == 1;
            addPdfBodyCell(table, r.departmentCode(), Element.ALIGN_LEFT, shaded);
            addPdfBodyCell(table, r.departmentName(), Element.ALIGN_LEFT, shaded);
            addPdfBodyCell(table, String.valueOf(r.purchaseOrderCount()), Element.ALIGN_RIGHT, shaded);
            addPdfBodyCell(table, formatCurrency(r.totalSpend()), Element.ALIGN_RIGHT, shaded);
            addPdfBodyCell(table, formatCurrency(r.annualBudget()), Element.ALIGN_RIGHT, shaded);
            addPdfBodyCell(table, formatPercent(r.budgetUtilizationPercentage()), Element.ALIGN_RIGHT, shaded);
            sumSpend = sumSpend.add(r.totalSpend());
            sumPos += r.purchaseOrderCount();
        }
        addPdfTotalCells(table, "TOTAL", "", String.valueOf(sumPos), formatCurrency(sumSpend), "", "100.00%");
        doc.add(table);
    }

    private void addPdfCategorySection(Document doc, List<CategorySpendResponse> rows) throws DocumentException {
        addPdfSectionTitle(doc, "3. Category-Wise Spending");
        PdfPTable table = createPdfTable(new float[]{1.4f, 2.8f, 0.9f, 1.6f, 1.6f, 1.2f});
        addPdfHeaderCells(table, "Code", "Category", "POs", "Total Spend", "Received Value", "Share %");

        if (rows.isEmpty()) {
            addPdfEmptyMessageRow(table, 6);
            doc.add(table);
            return;
        }

        BigDecimal sumSpend = BigDecimal.ZERO;
        BigDecimal sumReceived = BigDecimal.ZERO;
        long sumPos = 0;
        for (int i = 0; i < rows.size(); i++) {
            CategorySpendResponse r = rows.get(i);
            boolean shaded = i % 2 == 1;
            addPdfBodyCell(table, r.categoryCode(), Element.ALIGN_LEFT, shaded);
            addPdfBodyCell(table, r.categoryName(), Element.ALIGN_LEFT, shaded);
            addPdfBodyCell(table, String.valueOf(r.purchaseOrderCount()), Element.ALIGN_RIGHT, shaded);
            addPdfBodyCell(table, formatCurrency(r.totalSpend()), Element.ALIGN_RIGHT, shaded);
            addPdfBodyCell(table, formatCurrency(r.receivedValue()), Element.ALIGN_RIGHT, shaded);
            addPdfBodyCell(table, formatPercent(r.shareOfTotalSpendPercentage()), Element.ALIGN_RIGHT, shaded);
            sumSpend = sumSpend.add(r.totalSpend());
            sumReceived = sumReceived.add(r.receivedValue());
            sumPos += r.purchaseOrderCount();
        }
        addPdfTotalCells(table, "TOTAL", "", String.valueOf(sumPos),
                formatCurrency(sumSpend), formatCurrency(sumReceived), "100.00%");
        doc.add(table);
    }

    private void addPdfSupplierPerformanceSection(Document doc, List<SupplierPerformanceResponse> rows)
            throws DocumentException {
        addPdfSectionTitle(doc, "4. Supplier Performance Summary");
        PdfPTable table = createPdfTable(new float[]{2.4f, 1.2f, 0.9f, 1.2f, 0.8f, 1.5f, 1.2f, 1.2f});
        addPdfHeaderCells(table, "Supplier", "Status", "Rating", "On-Time %", "POs",
                "Total Spend", "Fulfillment %", "Quality %");

        if (rows.isEmpty()) {
            addPdfEmptyMessageRow(table, 8);
            doc.add(table);
            return;
        }

        for (int i = 0; i < rows.size(); i++) {
            SupplierPerformanceResponse r = rows.get(i);
            boolean shaded = i % 2 == 1;
            addPdfBodyCell(table, r.supplierCode() + " - " + r.supplierName(), Element.ALIGN_LEFT, shaded);
            addPdfBodyCell(table, r.status().name(), Element.ALIGN_LEFT, shaded);
            addPdfBodyCell(table, r.rating().setScale(2, RoundingMode.HALF_UP).toPlainString(), Element.ALIGN_RIGHT, shaded);
            addPdfBodyCell(table, formatPercent(r.onTimeDeliveryPercentage()), Element.ALIGN_RIGHT, shaded);
            addPdfBodyCell(table, String.valueOf(r.totalPurchaseOrders()), Element.ALIGN_RIGHT, shaded);
            addPdfBodyCell(table, formatCurrency(r.totalSpend()), Element.ALIGN_RIGHT, shaded);
            addPdfBodyCell(table, formatPercent(r.fulfillmentRatePercentage()), Element.ALIGN_RIGHT, shaded);
            addPdfBodyCell(table, formatPercent(r.qualityAcceptanceRatePercentage()), Element.ALIGN_RIGHT, shaded);
        }
        doc.add(table);
    }

    private void addPdfMonthlyTrendsSection(Document doc, List<MonthlySpendTrendResponse> rows)
            throws DocumentException {
        addPdfSectionTitle(doc, "5. Monthly Procurement Trends");
        PdfPTable table = createPdfTable(new float[]{1.8f, 1.2f, 2.0f, 1.4f, 2.0f});
        addPdfHeaderCells(table, "Month", "PO Count", "Total Spend", "Receipts", "Received Value");

        if (rows.isEmpty()) {
            addPdfEmptyMessageRow(table, 5);
            doc.add(table);
            return;
        }

        long sumPos = 0;
        long sumGr = 0;
        BigDecimal sumSpend = BigDecimal.ZERO;
        BigDecimal sumReceived = BigDecimal.ZERO;
        for (int i = 0; i < rows.size(); i++) {
            MonthlySpendTrendResponse r = rows.get(i);
            boolean shaded = i % 2 == 1;
            addPdfBodyCell(table, r.yearMonth(), Element.ALIGN_LEFT, shaded);
            addPdfBodyCell(table, String.valueOf(r.purchaseOrderCount()), Element.ALIGN_RIGHT, shaded);
            addPdfBodyCell(table, formatCurrency(r.totalSpend()), Element.ALIGN_RIGHT, shaded);
            addPdfBodyCell(table, String.valueOf(r.goodsReceiptCount()), Element.ALIGN_RIGHT, shaded);
            addPdfBodyCell(table, formatCurrency(r.receivedValue()), Element.ALIGN_RIGHT, shaded);
            sumPos += r.purchaseOrderCount();
            sumGr += r.goodsReceiptCount();
            sumSpend = sumSpend.add(r.totalSpend());
            sumReceived = sumReceived.add(r.receivedValue());
        }
        addPdfTotalCells(table, "TOTAL", String.valueOf(sumPos), formatCurrency(sumSpend),
                String.valueOf(sumGr), formatCurrency(sumReceived));
        doc.add(table);
    }

    private void addPdfOrderReceiptStatsSection(Document doc, OrderAndReceiptStatsResponse stats)
            throws DocumentException {
        addPdfSectionTitle(doc, "6. Purchase Order & Goods Receipt Statistics");
        PdfPTable table = createPdfTable(new float[]{2.5f, 1.5f, 2.5f, 1.5f});
        addPdfHeaderCells(table, "Order Metric", "Value", "Receipt Metric", "Value");

        addPdfKeyValuePairRow(table, "Committed Spend", formatCurrency(stats.totalCommittedSpend()),
                "Total Units Ordered", String.valueOf(stats.totalUnitsOrdered()), false);
        addPdfKeyValuePairRow(table, "Pending Order Value", formatCurrency(stats.pendingOrderValue()),
                "Total Units Received", String.valueOf(stats.totalUnitsReceived()), true);
        addPdfKeyValuePairRow(table, "Completed Order Value", formatCurrency(stats.completedOrderValue()),
                "Total Units Pending", String.valueOf(stats.totalUnitsPending()), false);
        addPdfKeyValuePairRow(table, "Draft Orders", String.valueOf(stats.poStatusBreakdown().getOrDefault(POStatus.DRAFT, 0L)),
                "Total Units Accepted", String.valueOf(stats.totalUnitsAccepted()), true);
        addPdfKeyValuePairRow(table, "Issued / Ack / Partial Orders",
                String.valueOf(stats.poStatusBreakdown().getOrDefault(POStatus.ISSUED, 0L)
                        + stats.poStatusBreakdown().getOrDefault(POStatus.ACKNOWLEDGED, 0L)
                        + stats.poStatusBreakdown().getOrDefault(POStatus.PARTIALLY_RECEIVED, 0L)),
                "Total Units Rejected", String.valueOf(stats.totalUnitsRejected()), false);
        addPdfKeyValuePairRow(table, "Completed (Received / Closed)", String.valueOf(stats.completedPurchaseOrders()),
                "Discrepancy Rate", formatPercent(stats.discrepancyRatePercentage()), true);

        doc.add(table);
    }

    private int writeSheetBanner(Sheet sheet, ExcelStyles styles, String title, Instant generatedAt, String period) {
        Row titleRow = sheet.createRow(0);
        Cell titleCell = titleRow.createCell(0);
        titleCell.setCellValue(title);
        titleCell.setCellStyle(styles.title);

        Row genRow = sheet.createRow(1);
        setTextCell(genRow, 0, "Generated At", styles.meta);
        setTextCell(genRow, 1, GENERATED_AT_FORMAT.format(generatedAt), styles.meta);

        Row periodRow = sheet.createRow(2);
        setTextCell(periodRow, 0, "Reporting Period", styles.meta);
        setTextCell(periodRow, 1, period, styles.meta);

        return 4;
    }

    private void writeHeaderCells(Row row, CellStyle style, String... headers) {
        for (int i = 0; i < headers.length; i++) {
            Cell cell = row.createCell(i);
            cell.setCellValue(headers[i]);
            cell.setCellStyle(style);
        }
    }

    private int writeKpiCurrencyRow(Sheet sheet, ExcelStyles styles, int rowIdx, String label, BigDecimal value) {
        Row row = sheet.createRow(rowIdx);
        setTextCell(row, 0, label, styles.text);
        setCurrencyCell(row, 1, value, styles.currency);
        return rowIdx + 1;
    }

    private int writeKpiIntRow(Sheet sheet, ExcelStyles styles, int rowIdx, String label, long value) {
        Row row = sheet.createRow(rowIdx);
        setTextCell(row, 0, label, styles.text);
        setIntCell(row, 1, value, styles.integer);
        return rowIdx + 1;
    }

    private int writeKpiPercentRow(Sheet sheet, ExcelStyles styles, int rowIdx, String label, BigDecimal value) {
        Row row = sheet.createRow(rowIdx);
        setTextCell(row, 0, label, styles.text);
        setPercentCell(row, 1, value, styles.percent);
        return rowIdx + 1;
    }

    private void writeEmptyRow(Sheet sheet, ExcelStyles styles, int rowIdx, int columnCount) {
        Row row = sheet.createRow(rowIdx);
        setTextCell(row, 0, "No data available for the selected period.", styles.meta);
        for (int i = 1; i < columnCount; i++) {
            setTextCell(row, i, "", styles.meta);
        }
    }

    private void setTextCell(Row row, int col, String value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(value != null ? value : "");
        cell.setCellStyle(style);
    }

    private void setCurrencyCell(Row row, int col, BigDecimal value, CellStyle style) {
        Cell cell = row.createCell(col);
        BigDecimal scaled = (value != null ? value : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        cell.setCellValue(scaled.doubleValue());
        cell.setCellStyle(style);
    }

    private void setDecimalCell(Row row, int col, BigDecimal value, CellStyle style) {
        Cell cell = row.createCell(col);
        BigDecimal scaled = (value != null ? value : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        cell.setCellValue(scaled.doubleValue());
        cell.setCellStyle(style);
    }

    private void setPercentCell(Row row, int col, BigDecimal percentageOutOf100, CellStyle style) {
        Cell cell = row.createCell(col);
        BigDecimal fraction = (percentageOutOf100 != null ? percentageOutOf100 : BigDecimal.ZERO)
                .divide(HUNDRED, 4, RoundingMode.HALF_UP);
        cell.setCellValue(fraction.doubleValue());
        cell.setCellStyle(style);
    }

    private void setIntCell(Row row, int col, long value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue((double) value);
        cell.setCellStyle(style);
    }

    private void setColumnWidths(Sheet sheet, int... widthsInChars) {
        for (int i = 0; i < widthsInChars.length; i++) {
            sheet.setColumnWidth(i, widthsInChars[i] * 256);
        }
    }

    private void addPdfSectionTitle(Document doc, String text) throws DocumentException {
        Font sectionFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 11, PDF_NAVY);
        Paragraph p = new Paragraph(text, sectionFont);
        p.setSpacingBefore(10f);
        p.setSpacingAfter(4f);
        doc.add(p);
    }

    private PdfPTable createPdfTable(float[] relativeWidths) {
        PdfPTable table = new PdfPTable(relativeWidths);
        table.setWidthPercentage(100f);
        table.setSpacingAfter(6f);
        table.setHeaderRows(1);
        return table;
    }

    private void addPdfHeaderCells(PdfPTable table, String... labels) {
        Font headerFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8.5f, Color.WHITE);
        for (String label : labels) {
            PdfPCell cell = new PdfPCell(new Phrase(label, headerFont));
            cell.setBackgroundColor(PDF_NAVY);
            cell.setBorderColor(PDF_NAVY);
            cell.setPadding(5f);
            table.addCell(cell);
        }
    }

    private void addPdfKeyValuePairRow(
            PdfPTable table, String key1, String val1, String key2, String val2, boolean shaded
    ) {
        addPdfBodyCell(table, key1, Element.ALIGN_LEFT, shaded);
        addPdfBodyCell(table, val1, Element.ALIGN_RIGHT, shaded);
        addPdfBodyCell(table, key2, Element.ALIGN_LEFT, shaded);
        addPdfBodyCell(table, val2, Element.ALIGN_RIGHT, shaded);
    }

    private void addPdfBodyCell(PdfPTable table, String text, int alignment, boolean shaded) {
        Font bodyFont = FontFactory.getFont(FontFactory.HELVETICA, 8f, Color.BLACK);
        PdfPCell cell = new PdfPCell(new Phrase(text != null ? text : "", bodyFont));
        cell.setHorizontalAlignment(alignment);
        cell.setBorderColor(PDF_BORDER);
        cell.setPadding(4.5f);
        if (shaded) {
            cell.setBackgroundColor(PDF_ALT_ROW);
        }
        table.addCell(cell);
    }

    private void addPdfTotalCells(PdfPTable table, String... values) {
        Font boldFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8.5f, PDF_NAVY);
        for (int i = 0; i < values.length; i++) {
            PdfPCell cell = new PdfPCell(new Phrase(values[i], boldFont));
            cell.setHorizontalAlignment(i == 0 ? Element.ALIGN_LEFT : Element.ALIGN_RIGHT);
            cell.setBackgroundColor(PDF_TOTAL_BG);
            cell.setBorderColor(PDF_BORDER);
            cell.setPadding(5f);
            table.addCell(cell);
        }
    }

    private void addPdfEmptyMessageRow(PdfPTable table, int colSpan) {
        Font emptyFont = FontFactory.getFont(FontFactory.HELVETICA_OBLIQUE, 8.5f, Color.GRAY);
        PdfPCell cell = new PdfPCell(new Phrase("No records available for the selected reporting period.", emptyFont));
        cell.setColspan(colSpan);
        cell.setBorderColor(PDF_BORDER);
        cell.setPadding(6f);
        table.addCell(cell);
    }

    private String formatCurrency(BigDecimal amount) {
        BigDecimal scaled = (amount != null ? amount : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        return String.format("$%,.2f", scaled);
    }

    private String formatPercent(BigDecimal pct) {
        BigDecimal scaled = (pct != null ? pct : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        return scaled.toPlainString() + "%";
    }

    private String formatPeriod(LocalDate startDate, LocalDate endDate) {
        if (startDate == null && endDate == null) {
            return "All Dates";
        }
        if (startDate != null && endDate != null) {
            return startDate + " to " + endDate;
        }
        return startDate != null ? "From " + startDate : "Up to " + endDate;
    }

    private record ReportBundle(
            Instant generatedAt,
            String periodLabel,
            ProcurementKpiSummaryResponse kpiSummary,
            List<DepartmentSpendResponse> departmentSpend,
            List<CategorySpendResponse> categorySpend,
            List<SupplierSpendResponse> supplierSpend,
            List<MonthlySpendTrendResponse> monthlyTrends,
            List<SupplierPerformanceResponse> supplierPerformance,
            OrderAndReceiptStatsResponse orderAndReceiptStats
    ) {
    }

    private static final class ExcelStyles {
        private final CellStyle title;
        private final CellStyle meta;
        private final CellStyle header;
        private final CellStyle text;
        private final CellStyle integer;
        private final CellStyle decimal;
        private final CellStyle currency;
        private final CellStyle percent;
        private final CellStyle totalText;
        private final CellStyle totalInteger;
        private final CellStyle totalCurrency;
        private final CellStyle totalPercent;

        private ExcelStyles(Workbook wb) {
            DataFormat fmt = wb.createDataFormat();

            org.apache.poi.ss.usermodel.Font titleFont = wb.createFont();
            titleFont.setBold(true);
            titleFont.setFontHeightInPoints((short) 14);
            titleFont.setColor(IndexedColors.DARK_BLUE.getIndex());
            this.title = wb.createCellStyle();
            this.title.setFont(titleFont);

            org.apache.poi.ss.usermodel.Font metaFont = wb.createFont();
            metaFont.setFontHeightInPoints((short) 10);
            metaFont.setColor(IndexedColors.GREY_50_PERCENT.getIndex());
            this.meta = wb.createCellStyle();
            this.meta.setFont(metaFont);

            org.apache.poi.ss.usermodel.Font headerFont = wb.createFont();
            headerFont.setBold(true);
            headerFont.setColor(IndexedColors.WHITE.getIndex());
            this.header = wb.createCellStyle();
            this.header.setFont(headerFont);
            this.header.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
            this.header.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            applyThinBorders(this.header);

            this.text = wb.createCellStyle();
            applyThinBorders(this.text);

            this.integer = wb.createCellStyle();
            this.integer.setDataFormat(fmt.getFormat("#,##0"));
            applyThinBorders(this.integer);

            this.decimal = wb.createCellStyle();
            this.decimal.setDataFormat(fmt.getFormat("0.00"));
            applyThinBorders(this.decimal);

            this.currency = wb.createCellStyle();
            this.currency.setDataFormat(fmt.getFormat("$#,##0.00"));
            applyThinBorders(this.currency);

            this.percent = wb.createCellStyle();
            this.percent.setDataFormat(fmt.getFormat("0.00%"));
            applyThinBorders(this.percent);

            org.apache.poi.ss.usermodel.Font boldFont = wb.createFont();
            boldFont.setBold(true);

            this.totalText = baseTotalStyle(wb, boldFont);
            this.totalInteger = baseTotalStyle(wb, boldFont);
            this.totalInteger.setDataFormat(fmt.getFormat("#,##0"));
            this.totalCurrency = baseTotalStyle(wb, boldFont);
            this.totalCurrency.setDataFormat(fmt.getFormat("$#,##0.00"));
            this.totalPercent = baseTotalStyle(wb, boldFont);
            this.totalPercent.setDataFormat(fmt.getFormat("0.00%"));
        }

        private CellStyle baseTotalStyle(Workbook wb, org.apache.poi.ss.usermodel.Font boldFont) {
            CellStyle style = wb.createCellStyle();
            style.setFont(boldFont);
            style.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            applyThinBorders(style);
            return style;
        }

        private void applyThinBorders(CellStyle style) {
            style.setBorderBottom(BorderStyle.THIN);
            style.setBorderTop(BorderStyle.THIN);
            style.setBorderLeft(BorderStyle.THIN);
            style.setBorderRight(BorderStyle.THIN);
        }
    }

    private static final class FooterPageEvent extends PdfPageEventHelper {
        private final Font footerFont = FontFactory.getFont(FontFactory.HELVETICA, 8, Color.GRAY);
        private PdfTemplate totalTemplate;

        @Override
        public void onOpenDocument(PdfWriter writer, Document document) {
            totalTemplate = writer.getDirectContent().createTemplate(24, 12);
        }

        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            Rectangle page = document.getPageSize();
            float y = document.bottom() - 18f;
            ColumnText.showTextAligned(
                    writer.getDirectContent(),
                    Element.ALIGN_LEFT,
                    new Phrase("Vidzai Digital — Enterprise Procurement System", footerFont),
                    document.left(),
                    y,
                    0
            );
            String pageText = "Page " + writer.getPageNumber() + " of ";
            float rightX = page.getRight() - document.rightMargin() - 18f;
            ColumnText.showTextAligned(
                    writer.getDirectContent(),
                    Element.ALIGN_RIGHT,
                    new Phrase(pageText, footerFont),
                    rightX,
                    y,
                    0
            );
            writer.getDirectContent().addTemplate(totalTemplate, rightX + 2f, y);
        }

        @Override
        public void onCloseDocument(PdfWriter writer, Document document) {
            ColumnText.showTextAligned(
                    totalTemplate,
                    Element.ALIGN_LEFT,
                    new Phrase(String.valueOf(writer.getPageNumber() - 1), footerFont),
                    0,
                    0,
                    0
            );
        }
    }
}
