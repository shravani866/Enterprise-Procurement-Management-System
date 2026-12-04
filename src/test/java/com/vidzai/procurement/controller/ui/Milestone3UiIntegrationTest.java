package com.vidzai.procurement.controller.ui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import com.vidzai.procurement.dto.ApprovalActionRequest;
import com.vidzai.procurement.dto.GoodsReceiptCreateRequest;
import com.vidzai.procurement.dto.GoodsReceiptItemRequest;
import com.vidzai.procurement.dto.PurchaseOrderCreateRequest;
import com.vidzai.procurement.dto.RequisitionItemRequest;
import com.vidzai.procurement.dto.RequisitionRequest;
import com.vidzai.procurement.repository.DepartmentRepository;
import com.vidzai.procurement.repository.ProcurementCategoryRepository;
import com.vidzai.procurement.repository.SupplierRepository;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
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
class Milestone3UiIntegrationTest {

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
    void purchaseOrderAndGoodsReceiptUiRoutesRenderFilterAndConnectEndToEnd() throws Exception {
        // 1. Create and approve a requisition; verify PO list surfaces it ready for PO conversion
        long reqId = createAndApproveRequisition();

        mockMvc.perform(get("/ui/purchase-orders"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Approved Requisitions Ready for PO Generation")))
                .andExpect(content().string(containsString("/ui/analytics")))
                .andExpect(content().string(containsString("/ui/goods-receipts")));

        // 2. Generate and issue PO through existing REST backend
        Long supId = supplierRepository.findBySupplierCode("SUP-1001").orElseThrow().getId();
        MvcResult poRes = mockMvc.perform(post("/api/v1/purchase-orders")
                        .header("X-User", "proc.manager")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new PurchaseOrderCreateRequest(
                                reqId, supId, "NET_30", "Mumbai Hub", LocalDate.now().plusDays(10)))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode poJson = objectMapper.readTree(poRes.getResponse().getContentAsString());
        long poId = poJson.get("id").asLong();
        String poNumber = poJson.get("poNumber").asText();
        long poItemId = poJson.get("items").get(0).get("id").asLong();

        // 3. PO List & Draft Detail render valid Draft lifecycle actions
        mockMvc.perform(get("/ui/purchase-orders").param("status", "DRAFT").param("q", poNumber))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(poNumber)))
                .andExpect(content().string(containsString("Apex Enterprise Tech Pvt Ltd")));

        mockMvc.perform(get("/ui/purchase-orders/{id}", poId))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(poNumber)))
                .andExpect(content().string(containsString("Issue PO")))
                .andExpect(content().string(containsString("Fulfillment Progress")));

        // 4. Issue PO -> Goods Receipt workspace lists it as eligible
        mockMvc.perform(post("/api/v1/purchase-orders/{id}/issue", poId).header("X-User", "proc.manager"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/ui/goods-receipts").param("purchaseOrderId", String.valueOf(poId)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(poNumber)))
                .andExpect(content().string(containsString("Record Goods Receipt")))
                .andExpect(content().string(containsString("/api/v1/goods-receipts")));

        // 5. Submit partial receipt via REST API -> PO Detail and Receipt Inspector reflect progress
        MvcResult grRes = mockMvc.perform(post("/api/v1/goods-receipts")
                        .header("X-User", "proc.manager")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new GoodsReceiptCreateRequest(
                                poId, Instant.now(), "DN-UI-1", "Partial lot delivered", null,
                                List.of(new GoodsReceiptItemRequest(poItemId, 2, 2, 0, "Lot 1"))))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode grJson = objectMapper.readTree(grRes.getResponse().getContentAsString());
        long grId = grJson.get("id").asLong();
        String grNumber = grJson.get("receiptNumber").asText();

        mockMvc.perform(get("/ui/purchase-orders/{id}", poId))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("PARTIALLY_RECEIVED")))
                .andExpect(content().string(containsString("50.00%")))
                .andExpect(content().string(containsString(grNumber)));

        mockMvc.perform(get("/ui/goods-receipts")
                        .param("purchaseOrderId", String.valueOf(poId))
                        .param("receiptId", String.valueOf(grId)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Receipt Details: " + grNumber)))
                .andExpect(content().string(containsString("DN-UI-1")));
    }

    @Test
    void analyticsDashboardChartsApisAndPdfExcelDownloadsWorkEndToEnd() throws Exception {
        long reqId = createAndApproveRequisition();
        Long supId = supplierRepository.findBySupplierCode("SUP-1001").orElseThrow().getId();

        MvcResult poRes = mockMvc.perform(post("/api/v1/purchase-orders")
                        .header("X-User", "proc.manager")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new PurchaseOrderCreateRequest(
                                reqId, supId, "NET_30", "HQ", LocalDate.now().plusDays(7)))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode poJson = objectMapper.readTree(poRes.getResponse().getContentAsString());
        long poId = poJson.get("id").asLong();
        long poItemId = poJson.get("items").get(0).get("id").asLong();

        mockMvc.perform(post("/api/v1/purchase-orders/{id}/issue", poId).header("X-User", "proc.manager"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/goods-receipts")
                        .header("X-User", "proc.manager")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new GoodsReceiptCreateRequest(
                                poId, Instant.now(), "DN-DASH-1", "Complete", null,
                                List.of(new GoodsReceiptItemRequest(poItemId, 4, 4, 0, "All units ok"))))))
                .andExpect(status().isCreated());

        // 1. Analytics Dashboard renders KPI cards, Chart.js canvases, API endpoints, and download links
        mockMvc.perform(get("/ui/analytics"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Procurement Analytics &amp; Reports")))
                .andExpect(content().string(containsString("$4,000.00")))
                .andExpect(content().string(containsString("100.00%")))
                .andExpect(content().string(containsString("departmentSpendChart")))
                .andExpect(content().string(containsString("categorySpendChart")))
                .andExpect(content().string(containsString("monthlyTrendsChart")))
                .andExpect(content().string(containsString("supplierPerformanceChart")))
                .andExpect(content().string(containsString("/api/v1/analytics/spend/departments")))
                .andExpect(content().string(containsString("/api/v1/reports/procurement.pdf")))
                .andExpect(content().string(containsString("/api/v1/reports/procurement.xlsx")));

        // 2. Verify backing analytics JSON endpoint used by Chart.js matches DB state
        mockMvc.perform(get("/api/v1/analytics/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalSpend").value(4000.00))
                .andExpect(jsonPath("$.completedPurchaseOrders").value(1));

        // 3. Verify PDF and Excel downloads linked on the dashboard
        MvcResult pdfResult = mockMvc.perform(get("/api/v1/reports/procurement.pdf"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", MediaType.APPLICATION_PDF_VALUE))
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"procurement-report.pdf\""))
                .andReturn();
        try (PdfReader reader = new PdfReader(pdfResult.getResponse().getContentAsByteArray())) {
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1)).contains("$4,000.00");
        }

        MvcResult xlsxResult = mockMvc.perform(get("/api/v1/reports/procurement.xlsx"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type",
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"procurement-report.xlsx\""))
                .andReturn();
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(xlsxResult.getResponse().getContentAsByteArray()))) {
            assertThat(wb.getSheet("KPI Summary").getRow(5).getCell(1).getNumericCellValue()).isEqualTo(4000.00);
        }
    }

    @Test
    void invalidUiRoutesAndDateFiltersHandleErrorsGracefully() throws Exception {
        mockMvc.perform(get("/ui/purchase-orders/999999"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/ui/purchase-orders"))
                .andExpect(flash().attributeExists("errorMessage"));

        mockMvc.perform(get("/ui/goods-receipts").param("purchaseOrderId", "999999"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/ui/goods-receipts"))
                .andExpect(flash().attributeExists("errorMessage"));

        mockMvc.perform(get("/ui/goods-receipts").param("receiptId", "999999"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/ui/goods-receipts"))
                .andExpect(flash().attributeExists("errorMessage"));

        mockMvc.perform(get("/ui/analytics")
                        .param("startDate", "2026-12-31")
                        .param("endDate", "2026-12-01"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("cannot be after endDate")));
    }

    private long createAndApproveRequisition() throws Exception {
        Long deptId = departmentRepository.findByCode("IT").orElseThrow().getId();
        Long catId = categoryRepository.findByCode("IT_HW").orElseThrow().getId();
        Long supId = supplierRepository.findBySupplierCode("SUP-1001").orElseThrow().getId();

        RequisitionRequest req = new RequisitionRequest(
                "UI Milestone 3 Workstations",
                "Engineering batch",
                deptId,
                catId,
                supId,
                "USD",
                LocalDate.now().plusDays(12),
                List.of(new RequisitionItemRequest("Workstation", "32GB RAM", 4, "EA", new BigDecimal("1000.00"), supId))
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

        return reqId;
    }
}
