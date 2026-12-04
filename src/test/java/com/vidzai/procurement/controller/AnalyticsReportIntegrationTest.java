package com.vidzai.procurement.controller;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vidzai.procurement.dto.ApprovalActionRequest;
import com.vidzai.procurement.dto.GoodsReceiptCreateRequest;
import com.vidzai.procurement.dto.GoodsReceiptItemRequest;
import com.vidzai.procurement.dto.POActionRequest;
import com.vidzai.procurement.dto.PurchaseOrderCreateRequest;
import com.vidzai.procurement.dto.RequisitionItemRequest;
import com.vidzai.procurement.dto.RequisitionRequest;
import com.vidzai.procurement.repository.DepartmentRepository;
import com.vidzai.procurement.repository.ProcurementCategoryRepository;
import com.vidzai.procurement.repository.SupplierRepository;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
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
class AnalyticsReportIntegrationTest {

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
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private EntityManager entityManager;

    @Test
    void emptyTransactionTablesReturnZeroKpisAndEmptySpendLists() throws Exception {
        mockMvc.perform(get("/api/v1/analytics/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalSpend").value(0.00))
                .andExpect(jsonPath("$.totalPurchaseOrders").value(0))
                .andExpect(jsonPath("$.totalGoodsReceipts").value(0))
                .andExpect(jsonPath("$.activeSuppliers").value(2));

        mockMvc.perform(get("/api/v1/analytics/spend/departments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        mockMvc.perform(get("/api/v1/analytics/spend/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        mockMvc.perform(get("/api/v1/analytics/spend/suppliers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        mockMvc.perform(get("/api/v1/analytics/spend/monthly-trends"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        mockMvc.perform(get("/api/v1/analytics/orders-receipts/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalPurchaseOrders").value(0))
                .andExpect(jsonPath("$.totalCommittedSpend").value(0.00));

        mockMvc.perform(get("/api/v1/analytics/suppliers/performance")
                        .param("status", "ACTIVE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));
    }

    @Test
    void calculatesRealSpendGroupingsTrendsSupplierPerformanceAndDateFiltersEndToEnd() throws Exception {
        // PO 1: IT + IT_HW + SUP-1001, total 3000.00, 2 receipts (2 units + 1 unit = 3/3 COMPLETE)
        JsonNode po1 = createAndIssuePo("IT", "IT_HW", "SUP-1001", "Laptop Batch", 3, "1000.00",
                LocalDate.now(ZoneOffset.UTC).plusDays(5));
        long po1Id = po1.get("id").asLong();
        long po1ItemId = po1.get("items").get(0).get("id").asLong();

        mockMvc.perform(post("/api/v1/goods-receipts")
                        .header("X-User", "proc.manager")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new GoodsReceiptCreateRequest(
                                po1Id, Instant.now(), "DN-A1", "Partial", null,
                                List.of(new GoodsReceiptItemRequest(po1ItemId, 2, 2, 0, "Lot 1"))))))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/goods-receipts")
                        .header("X-User", "proc.manager")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new GoodsReceiptCreateRequest(
                                po1Id, Instant.now(), "DN-A2", "Final", null,
                                List.of(new GoodsReceiptItemRequest(po1ItemId, 1, 1, 0, "Lot 2"))))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.purchaseOrderStatus").value("RECEIVED"));

        // PO 2: OPS + IT_SW + SUP-1002, total 1500.00, 1 partial receipt with 1 rejected unit (2 of 3 units)
        JsonNode po2 = createAndIssuePo("OPS", "IT_SW", "SUP-1002", "Cloud Nodes", 3, "500.00",
                LocalDate.now(ZoneOffset.UTC).minusDays(2));
        long po2Id = po2.get("id").asLong();
        long po2ItemId = po2.get("items").get(0).get("id").asLong();

        mockMvc.perform(post("/api/v1/goods-receipts")
                        .header("X-User", "proc.manager")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new GoodsReceiptCreateRequest(
                                po2Id, Instant.now(), "DN-B1", "Late partial", null,
                                List.of(new GoodsReceiptItemRequest(po2ItemId, 2, 1, 1, "1 license defective"))))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DISCREPANCY"));

        // PO 3: CANCELLED PO for 4000.00 (must NOT be included in spend)
        JsonNode po3 = createAndIssuePo("IT", "IT_HW", "SUP-1001", "Cancelled Monitors", 4, "1000.00", null);
        long po3Id = po3.get("id").asLong();
        mockMvc.perform(post("/api/v1/purchase-orders/{id}/cancel", po3Id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new POActionRequest("Budget shift", null))))
                .andExpect(status().isOk());

        // Move po1 created_at to previous month in DB to verify multi-month trend + date filtering
        LocalDate priorMonthDate = LocalDate.now(ZoneOffset.UTC).minusMonths(1).withDayOfMonth(15);
        entityManager.flush();
        jdbcTemplate.update(
                "UPDATE purchase_orders SET created_at = ? WHERE id = ?",
                Timestamp.from(priorMonthDate.atTime(10, 0).toInstant(ZoneOffset.UTC)),
                po1Id
        );
        entityManager.clear();

        // 1. Headline KPI summary (all dates): spend = 3000 + 1500 = 4500.00; received value = 3000 + 1000 = 4000.00
        mockMvc.perform(get("/api/v1/analytics/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalSpend").value(4500.00))
                .andExpect(jsonPath("$.totalReceivedValue").value(4000.00))
                .andExpect(jsonPath("$.outstandingSpend").value(500.00))
                .andExpect(jsonPath("$.totalPurchaseOrders").value(3))
                .andExpect(jsonPath("$.pendingPurchaseOrders").value(1))
                .andExpect(jsonPath("$.completedPurchaseOrders").value(1))
                .andExpect(jsonPath("$.cancelledPurchaseOrders").value(1))
                .andExpect(jsonPath("$.totalGoodsReceipts").value(3))
                .andExpect(jsonPath("$.totalUnitsOrdered").value(6))
                .andExpect(jsonPath("$.totalUnitsReceived").value(5))
                .andExpect(jsonPath("$.totalUnitsAccepted").value(4))
                .andExpect(jsonPath("$.totalUnitsRejected").value(1))
                .andExpect(jsonPath("$.qualityAcceptanceRatePercentage").value(80.00));

        // 2. Department spend breakdown
        mockMvc.perform(get("/api/v1/analytics/spend/departments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].departmentCode").value("IT"))
                .andExpect(jsonPath("$[0].totalSpend").value(3000.00))
                .andExpect(jsonPath("$[1].departmentCode").value("OPS"))
                .andExpect(jsonPath("$[1].totalSpend").value(1500.00));

        // 3. Category spend breakdown
        mockMvc.perform(get("/api/v1/analytics/spend/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].categoryCode").value("IT_HW"))
                .andExpect(jsonPath("$[0].totalSpend").value(3000.00))
                .andExpect(jsonPath("$[1].categoryCode").value("IT_SW"))
                .andExpect(jsonPath("$[1].totalSpend").value(1500.00));

        // 4. Supplier spend breakdown
        mockMvc.perform(get("/api/v1/analytics/spend/suppliers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].supplierCode").value("SUP-1001"))
                .andExpect(jsonPath("$[0].totalSpend").value(3000.00))
                .andExpect(jsonPath("$[1].supplierCode").value("SUP-1002"))
                .andExpect(jsonPath("$[1].totalSpend").value(1500.00));

        // 5. Monthly trends span priorMonth and current month
        mockMvc.perform(get("/api/v1/analytics/spend/monthly-trends"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));

        // 6. Supplier performance comparison: SUP-1001 on-time (100%), SUP-1002 late (0%)
        mockMvc.perform(get("/api/v1/analytics/suppliers/performance").param("status", "ACTIVE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].supplierCode").value("SUP-1001"))
                .andExpect(jsonPath("$[0].onTimeDeliveryPercentage").value(100.00))
                .andExpect(jsonPath("$[0].fulfillmentRatePercentage").value(100.00))
                .andExpect(jsonPath("$[1].supplierCode").value("SUP-1002"))
                .andExpect(jsonPath("$[1].onTimeDeliveryPercentage").value(0.00))
                .andExpect(jsonPath("$[1].qualityAcceptanceRatePercentage").value(50.00));

        // 7. Order and receipt statistics
        mockMvc.perform(get("/api/v1/analytics/orders-receipts/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalPurchaseOrders").value(3))
                .andExpect(jsonPath("$.totalCommittedSpend").value(4500.00))
                .andExpect(jsonPath("$.completedOrderValue").value(3000.00))
                .andExpect(jsonPath("$.pendingOrderValue").value(1500.00))
                .andExpect(jsonPath("$.totalUnitsPending").value(1));

        // 8. Date-range filter restricts to priorMonthDate only -> only PO1 (3000.00)
        mockMvc.perform(get("/api/v1/analytics/summary")
                        .param("startDate", priorMonthDate.toString())
                        .param("endDate", priorMonthDate.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalSpend").value(3000.00))
                .andExpect(jsonPath("$.totalPurchaseOrders").value(1));

        // 9. Out-of-range past dates return empty totals; invalid range returns 422
        mockMvc.perform(get("/api/v1/analytics/summary")
                        .param("startDate", "2020-01-01")
                        .param("endDate", "2020-12-31"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalSpend").value(0.00));

        mockMvc.perform(get("/api/v1/analytics/summary")
                        .param("startDate", "2026-12-31")
                        .param("endDate", "2026-12-01"))
                .andExpect(status().isUnprocessableEntity());
    }

    private JsonNode createAndIssuePo(
            String deptCode,
            String categoryCode,
            String supplierCode,
            String itemName,
            int quantity,
            String unitPrice,
            LocalDate expectedDeliveryDate
    ) throws Exception {
        Long deptId = departmentRepository.findByCode(deptCode).orElseThrow().getId();
        Long catId = categoryRepository.findByCode(categoryCode).orElseThrow().getId();
        Long supId = supplierRepository.findBySupplierCode(supplierCode).orElseThrow().getId();

        RequisitionRequest req = new RequisitionRequest(
                itemName + " Req",
                "Analytics test requisition",
                deptId,
                catId,
                supId,
                "USD",
                LocalDate.now().plusDays(14),
                List.of(new RequisitionItemRequest(
                        itemName, "Test item", quantity, "EA", new BigDecimal(unitPrice), supId))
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
                                reqId, supId, "NET_30", "HQ Receiving", expectedDeliveryDate))))
                .andExpect(status().isCreated())
                .andReturn();
        long poId = objectMapper.readTree(poRes.getResponse().getContentAsString()).get("id").asLong();

        MvcResult issuedRes = mockMvc.perform(post("/api/v1/purchase-orders/{id}/issue", poId)
                        .header("X-User", "proc.manager"))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(issuedRes.getResponse().getContentAsString());
    }
}
