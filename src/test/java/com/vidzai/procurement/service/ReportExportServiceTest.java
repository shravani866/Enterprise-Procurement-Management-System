package com.vidzai.procurement.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import com.vidzai.procurement.dto.ApprovalActionRequest;
import com.vidzai.procurement.dto.CategorySpendResponse;
import com.vidzai.procurement.dto.DepartmentSpendResponse;
import com.vidzai.procurement.dto.GoodsReceiptCreateRequest;
import com.vidzai.procurement.dto.GoodsReceiptItemRequest;
import com.vidzai.procurement.dto.MonthlySpendTrendResponse;
import com.vidzai.procurement.dto.OrderAndReceiptStatsResponse;
import com.vidzai.procurement.dto.ProcurementKpiSummaryResponse;
import com.vidzai.procurement.dto.PurchaseOrderCreateRequest;
import com.vidzai.procurement.dto.RequisitionItemRequest;
import com.vidzai.procurement.dto.RequisitionRequest;
import com.vidzai.procurement.dto.SupplierPerformanceResponse;
import com.vidzai.procurement.dto.SupplierSpendResponse;
import com.vidzai.procurement.entity.enums.GoodsReceiptStatus;
import com.vidzai.procurement.entity.enums.POStatus;
import com.vidzai.procurement.entity.enums.SupplierStatus;
import com.vidzai.procurement.exception.BusinessRuleException;
import com.vidzai.procurement.repository.DepartmentRepository;
import com.vidzai.procurement.repository.ProcurementCategoryRepository;
import com.vidzai.procurement.repository.SupplierRepository;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@WithMockUser(username = "proc.manager", roles = {"PROCUREMENT_MANAGER"})
class ReportExportServiceTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private DepartmentRepository departmentRepository;
    @Autowired
    private ProcurementCategoryRepository categoryRepository;
    @Autowired
    private SupplierRepository supplierRepository;

    @Test
    void generatesStructuredExcelWorkbookAndPdfWithActualContentAndTotals() throws Exception {
        ProcurementAnalyticsService mockAnalytics = mock(ProcurementAnalyticsService.class);
        ReportExportService exportService = new ReportExportService(mockAnalytics);

        LocalDate start = LocalDate.of(2026, 11, 1);
        LocalDate end = LocalDate.of(2026, 12, 31);

        ProcurementKpiSummaryResponse kpi = new ProcurementKpiSummaryResponse(
                start, end,
                new BigDecimal("12500.00"), new BigDecimal("10000.00"), new BigDecimal("2500.00"),
                new BigDecimal("6250.00"), 2L, 0L, 1L, 1L, 0L, 2L, 1L, 1L, 0L,
                10L, 8L, 8L, 0L, new BigDecimal("80.00"), new BigDecimal("100.00"), 2L
        );
        List<DepartmentSpendResponse> depts = List.of(
                new DepartmentSpendResponse(1L, "IT", "Information Technology", "CC-1001",
                        new BigDecimal("50000.00"), 2L, new BigDecimal("12500.00"),
                        new BigDecimal("10000.00"), new BigDecimal("25.00"), new BigDecimal("100.00"))
        );
        List<CategorySpendResponse> cats = List.of(
                new CategorySpendResponse(1L, "IT_HW", "IT Hardware", 2L,
                        new BigDecimal("12500.00"), new BigDecimal("10000.00"), new BigDecimal("100.00"))
        );
        List<SupplierSpendResponse> sups = List.of(
                new SupplierSpendResponse(1L, "SUP-1001", "Apex Enterprise Tech", SupplierStatus.ACTIVE,
                        2L, new BigDecimal("12500.00"), new BigDecimal("10000.00"), new BigDecimal("100.00"))
        );
        List<MonthlySpendTrendResponse> trends = List.of(
                new MonthlySpendTrendResponse(2026, 11, "2026-11", 1L,
                        new BigDecimal("5000.00"), 1L, new BigDecimal("5000.00")),
                new MonthlySpendTrendResponse(2026, 12, "2026-12", 1L,
                        new BigDecimal("7500.00"), 1L, new BigDecimal("5000.00"))
        );
        List<SupplierPerformanceResponse> perf = List.of(
                new SupplierPerformanceResponse(1L, "SUP-1001", "Apex Enterprise Tech", SupplierStatus.ACTIVE,
                        true, new BigDecimal("4.75"), new BigDecimal("100.00"), new BigDecimal("96.50"),
                        new BigDecimal("100.00"), 2L, 2L, 2L, 1L, 1L, 0L,
                        new BigDecimal("12500.00"), 10L, 8L, new BigDecimal("80.00"),
                        2L, 8L, 0L, new BigDecimal("100.00"))
        );
        OrderAndReceiptStatsResponse stats = buildStatsResponse(start, end, true);

        when(mockAnalytics.getKpiSummary(start, end)).thenReturn(kpi);
        when(mockAnalytics.getSpendByDepartment(start, end)).thenReturn(depts);
        when(mockAnalytics.getSpendByCategory(start, end)).thenReturn(cats);
        when(mockAnalytics.getSpendBySupplier(start, end)).thenReturn(sups);
        when(mockAnalytics.getMonthlySpendTrends(start, end)).thenReturn(trends);
        when(mockAnalytics.getSupplierPerformance(start, end, null)).thenReturn(perf);
        when(mockAnalytics.getOrderAndReceiptStats(start, end)).thenReturn(stats);

        byte[] xlsxBytes = exportService.exportProcurementExcel(start, end);
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(xlsxBytes))) {
            assertThat(wb.getNumberOfSheets()).isEqualTo(7);
            assertThat(wb.getSheetName(0)).isEqualTo("KPI Summary");
            assertThat(wb.getSheetName(1)).isEqualTo("Department Spend");
            assertThat(wb.getSheetName(2)).isEqualTo("Category Spend");
            assertThat(wb.getSheetName(3)).isEqualTo("Supplier Spend");
            assertThat(wb.getSheetName(4)).isEqualTo("Monthly Trends");
            assertThat(wb.getSheetName(5)).isEqualTo("Supplier Performance");
            assertThat(wb.getSheetName(6)).isEqualTo("Order & Receipt Stats");

            Sheet kpiSheet = wb.getSheet("KPI Summary");
            assertThat(kpiSheet.getRow(0).getCell(0).getStringCellValue())
                    .isEqualTo("Enterprise Procurement Analytics Report");
            assertThat(kpiSheet.getRow(5).getCell(0).getStringCellValue()).isEqualTo("Total Procurement Spend");
            assertThat(kpiSheet.getRow(5).getCell(1).getNumericCellValue()).isEqualTo(12500.00);

            Sheet deptSheet = wb.getSheet("Department Spend");
            assertThat(deptSheet.getRow(0).getCell(0).getStringCellValue()).isEqualTo("Dept Code");
            assertThat(deptSheet.getRow(1).getCell(1).getStringCellValue()).isEqualTo("Information Technology");
            assertThat(deptSheet.getRow(2).getCell(0).getStringCellValue()).isEqualTo("TOTAL");
            assertThat(deptSheet.getRow(2).getCell(5).getNumericCellValue()).isEqualTo(12500.00);
        }

        byte[] pdfBytes = exportService.exportProcurementPdf(start, end);
        assertThat(new String(pdfBytes, 0, 5)).isEqualTo("%PDF-");
        try (PdfReader reader = new PdfReader(pdfBytes)) {
            assertThat(reader.getNumberOfPages()).isGreaterThanOrEqualTo(1);
            PdfTextExtractor extractor = new PdfTextExtractor(reader);
            String pageText = extractor.getTextFromPage(1);
            assertThat(pageText).contains("Enterprise Procurement Analytics Report");
            assertThat(pageText).contains("1. Procurement KPI Summary");
            assertThat(pageText).contains("Information Technology");
            assertThat(pageText).contains("Page 1 of");
        }
    }

    @Test
    void handlesEmptyDatasetsAndPropagatesInvalidParameterExceptions() throws Exception {
        ProcurementAnalyticsService mockAnalytics = mock(ProcurementAnalyticsService.class);
        ReportExportService exportService = new ReportExportService(mockAnalytics);

        ProcurementKpiSummaryResponse emptyKpi = new ProcurementKpiSummaryResponse(
                null, null, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L,
                BigDecimal.ZERO, BigDecimal.ZERO, 0L
        );
        OrderAndReceiptStatsResponse emptyStats = buildStatsResponse(null, null, false);

        when(mockAnalytics.getKpiSummary(null, null)).thenReturn(emptyKpi);
        when(mockAnalytics.getSpendByDepartment(null, null)).thenReturn(List.of());
        when(mockAnalytics.getSpendByCategory(null, null)).thenReturn(List.of());
        when(mockAnalytics.getSpendBySupplier(null, null)).thenReturn(List.of());
        when(mockAnalytics.getMonthlySpendTrends(null, null)).thenReturn(List.of());
        when(mockAnalytics.getSupplierPerformance(null, null, null)).thenReturn(List.of());
        when(mockAnalytics.getOrderAndReceiptStats(null, null)).thenReturn(emptyStats);

        byte[] xlsxBytes = exportService.exportProcurementExcel(null, null);
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(xlsxBytes))) {
            assertThat(wb.getSheet("Department Spend").getRow(1).getCell(0).getStringCellValue())
                    .contains("No data available");
            assertThat(wb.getSheet("Supplier Performance").getRow(1).getCell(0).getStringCellValue())
                    .contains("No data available");
        }

        byte[] pdfBytes = exportService.exportProcurementPdf(null, null);
        try (PdfReader reader = new PdfReader(pdfBytes)) {
            String text = new PdfTextExtractor(reader).getTextFromPage(1);
            assertThat(text).contains("No records available");
        }

        LocalDate badStart = LocalDate.of(2026, 12, 10);
        LocalDate badEnd = LocalDate.of(2026, 12, 1);
        when(mockAnalytics.getKpiSummary(badStart, badEnd))
                .thenThrow(new BusinessRuleException("startDate cannot be after endDate"));

        assertThatThrownBy(() -> exportService.exportProcurementExcel(badStart, badEnd))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> exportService.exportProcurementPdf(badStart, badEnd))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void downloadEndpointsReturnCorrectHeadersAndDynamicDatabaseExports() throws Exception {
        createSampleOrderAndReceipt();

        LocalDate today = LocalDate.now();
        String expectedXlsxDisposition = "attachment; filename=\"procurement-report-" + today + "-to-" + today + ".xlsx\"";
        MvcResult xlsxResult = mockMvc.perform(get("/api/v1/reports/procurement.xlsx")
                        .param("startDate", today.toString())
                        .param("endDate", today.toString()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type",
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .andExpect(header().string("Content-Disposition", expectedXlsxDisposition))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andReturn();

        byte[] xlsxBody = xlsxResult.getResponse().getContentAsByteArray();
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(xlsxBody))) {
            assertThat(wb.getSheet("KPI Summary").getRow(5).getCell(1).getNumericCellValue()).isEqualTo(2400.00);
            assertThat(wb.getSheet("Department Spend").getRow(1).getCell(0).getStringCellValue()).isEqualTo("IT");
        }

        MvcResult pdfResult = mockMvc.perform(get("/api/v1/reports/procurement.pdf"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", MediaType.APPLICATION_PDF_VALUE))
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"procurement-report.pdf\""))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andReturn();

        byte[] pdfBody = pdfResult.getResponse().getContentAsByteArray();
        try (PdfReader reader = new PdfReader(pdfBody)) {
            String fullText = new PdfTextExtractor(reader).getTextFromPage(1);
            assertThat(fullText).contains("Enterprise Procurement Analytics Report");
            assertThat(fullText).contains("$2,400.00");
        }

        // Invalid date range -> 422 Unprocessable Entity
        mockMvc.perform(get("/api/v1/reports/procurement.xlsx")
                        .param("startDate", "2026-12-31")
                        .param("endDate", "2026-12-01"))
                .andExpect(status().isUnprocessableEntity());

        // Malformed query date -> 400 Bad Request
        mockMvc.perform(get("/api/v1/reports/procurement.pdf")
                        .param("startDate", "not-a-date"))
                .andExpect(status().isBadRequest());
    }

    private OrderAndReceiptStatsResponse buildStatsResponse(LocalDate start, LocalDate end, boolean populated) {
        Map<POStatus, Long> poMap = new EnumMap<>(POStatus.class);
        for (POStatus s : POStatus.values()) {
            poMap.put(s, 0L);
        }
        Map<GoodsReceiptStatus, Long> grMap = new EnumMap<>(GoodsReceiptStatus.class);
        for (GoodsReceiptStatus s : GoodsReceiptStatus.values()) {
            grMap.put(s, 0L);
        }
        if (populated) {
            poMap.put(POStatus.RECEIVED, 1L);
            poMap.put(POStatus.PARTIALLY_RECEIVED, 1L);
            grMap.put(GoodsReceiptStatus.COMPLETE, 1L);
            grMap.put(GoodsReceiptStatus.PARTIAL, 1L);
            return new OrderAndReceiptStatsResponse(
                    start, end, 2L, 1L, 1L, 0L, poMap,
                    new BigDecimal("12500.00"), new BigDecimal("7500.00"), new BigDecimal("5000.00"),
                    new BigDecimal("6250.00"), 2L, grMap,
                    10L, 8L, 2L, 8L, 0L, new BigDecimal("10000.00"),
                    new BigDecimal("80.00"), new BigDecimal("100.00"), BigDecimal.ZERO
            );
        }
        return new OrderAndReceiptStatsResponse(
                start, end, 0L, 0L, 0L, 0L, poMap,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                0L, grMap, 0L, 0L, 0L, 0L, 0L, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO
        );
    }

    private void createSampleOrderAndReceipt() throws Exception {
        Long deptId = departmentRepository.findByCode("IT").orElseThrow().getId();
        Long catId = categoryRepository.findByCode("IT_HW").orElseThrow().getId();
        Long supId = supplierRepository.findBySupplierCode("SUP-1001").orElseThrow().getId();

        RequisitionRequest req = new RequisitionRequest(
                "Export Test Request",
                "Servers for export test",
                deptId,
                catId,
                supId,
                "USD",
                LocalDate.now().plusDays(10),
                List.of(new RequisitionItemRequest("Rack Server", "2U", 2, "EA", new BigDecimal("1200.00"), supId))
        );

        MvcResult draft = mockMvc.perform(post("/api/v1/requisitions")
                        .with(user("requester.it").roles("REQUESTER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andReturn();
        long reqId = objectMapper.readTree(draft.getResponse().getContentAsString()).get("id").asLong();

        MvcResult submit = mockMvc.perform(post("/api/v1/requisitions/{id}/submit", reqId)
                        .with(user("requester.it").roles("REQUESTER")))
                .andExpect(status().isOk())
                .andReturn();
        long step1Id = objectMapper.readTree(submit.getResponse().getContentAsString())
                .get("approvalSteps").get(0).get("id").asLong();

        mockMvc.perform(post("/api/v1/approvals/{stepId}/approve", step1Id)
                        .with(user("approver.it").roles("APPROVER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ApprovalActionRequest("Approved"))))
                .andExpect(status().isOk());

        MvcResult poRes = mockMvc.perform(post("/api/v1/purchase-orders")
                        .header("X-User", "proc.manager")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new PurchaseOrderCreateRequest(
                                reqId, supId, "NET_30", "DC 1", LocalDate.now().plusDays(7)))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode poJson = objectMapper.readTree(poRes.getResponse().getContentAsString());
        long poId = poJson.get("id").asLong();
        long poItemId = poJson.get("items").get(0).get("id").asLong();

        mockMvc.perform(post("/api/v1/purchase-orders/{id}/issue", poId)
                        .header("X-User", "proc.manager"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/goods-receipts")
                        .header("X-User", "proc.manager")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new GoodsReceiptCreateRequest(
                                poId, Instant.now(), "DN-EXP-1", "Inspected", null,
                                List.of(new GoodsReceiptItemRequest(poItemId, 2, 2, 0, "Complete"))))))
                .andExpect(status().isCreated());
    }
}
