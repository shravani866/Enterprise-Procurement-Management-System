package com.vidzai.procurement.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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
import com.vidzai.procurement.entity.GoodsReceipt;
import com.vidzai.procurement.entity.PurchaseOrder;
import com.vidzai.procurement.entity.enums.POStatus;
import com.vidzai.procurement.repository.AuditLogRepository;
import com.vidzai.procurement.repository.DepartmentRepository;
import com.vidzai.procurement.repository.GoodsReceiptRepository;
import com.vidzai.procurement.repository.ProcurementCategoryRepository;
import com.vidzai.procurement.repository.PurchaseOrderRepository;
import com.vidzai.procurement.repository.PurchaseRequisitionRepository;
import com.vidzai.procurement.repository.SupplierRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@WithMockUser(username = "proc.manager", roles = {"PROCUREMENT_MANAGER"})
class GoodsReceiptControllerIntegrationTest {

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
    private PurchaseOrderRepository purchaseOrderRepository;
    @Autowired
    private PurchaseRequisitionRepository requisitionRepository;
    @Autowired
    private GoodsReceiptRepository goodsReceiptRepository;
    @Autowired
    private AuditLogRepository auditLogRepository;

    @Test
    void partialThenFinalReceiptsUpdatePoStatusTrackQuantitiesAndAllowClose() throws Exception {
        JsonNode poJson = createIssuedPo(true);
        long poId = poJson.get("id").asLong();
        long item1Id = poJson.get("items").get(0).get("id").asLong();
        long item2Id = poJson.get("items").get(1).get("id").asLong();

        // First partial receipt: 1 of 2 laptops
        GoodsReceiptCreateRequest partialReq = new GoodsReceiptCreateRequest(
                poId,
                Instant.parse("2026-12-04T09:00:00Z"),
                "DN-PART-01",
                "First shipment received",
                poJson.get("version").asLong(),
                List.of(new GoodsReceiptItemRequest(item1Id, 1, 1, 0, "Lot 1"))
        );

        MvcResult gr1Res = mockMvc.perform(post("/api/v1/goods-receipts")
                        .header("X-User", "proc.manager")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(partialReq)))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.status").value("PARTIAL"))
                .andExpect(jsonPath("$.purchaseOrderStatus").value("PARTIALLY_RECEIVED"))
                .andExpect(jsonPath("$.totalReceivedValue").value(1500.00))
                .andExpect(jsonPath("$.items[0].previouslyReceivedQuantity").value(0))
                .andExpect(jsonPath("$.items[0].quantityReceived").value(1))
                .andExpect(jsonPath("$.items[0].cumulativeReceivedQuantity").value(1))
                .andExpect(jsonPath("$.items[0].remainingQuantity").value(1))
                .andReturn();
        long gr1Id = objectMapper.readTree(gr1Res.getResponse().getContentAsString()).get("id").asLong();

        // Summary shows 1 received, 6 remaining
        mockMvc.perform(get("/api/v1/goods-receipts/purchase-order/{poId}/summary", poId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PARTIALLY_RECEIVED"))
                .andExpect(jsonPath("$.totalOrderedQuantity").value(7))
                .andExpect(jsonPath("$.totalReceivedQuantity").value(1))
                .andExpect(jsonPath("$.totalRemainingQuantity").value(6))
                .andExpect(jsonPath("$.totalReceivedValue").value(1500.00))
                .andExpect(jsonPath("$.outstandingValue").value(3000.00));

        // Second receipt completes remaining quantities -> PO transitions to RECEIVED
        GoodsReceiptCreateRequest finalReq = new GoodsReceiptCreateRequest(
                poId,
                Instant.parse("2026-12-04T14:30:00Z"),
                "DN-FINAL-02",
                "Final balance received",
                null,
                List.of(
                        new GoodsReceiptItemRequest(item1Id, 1, 1, 0, "Remaining laptop"),
                        new GoodsReceiptItemRequest(item2Id, 5, 5, 0, "All docks")
                )
        );

        MvcResult gr2Res = mockMvc.perform(post("/api/v1/goods-receipts")
                        .header("X-User", "proc.manager")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(finalReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("COMPLETE"))
                .andExpect(jsonPath("$.purchaseOrderStatus").value("RECEIVED"))
                .andExpect(jsonPath("$.totalReceivedValue").value(3000.00))
                .andExpect(jsonPath("$.items[0].previouslyReceivedQuantity").value(1))
                .andExpect(jsonPath("$.items[0].cumulativeReceivedQuantity").value(2))
                .andExpect(jsonPath("$.items[0].remainingQuantity").value(0))
                .andReturn();
        long gr2Id = objectMapper.readTree(gr2Res.getResponse().getContentAsString()).get("id").asLong();

        // Retrieve by ID and list for PO
        mockMvc.perform(get("/api/v1/goods-receipts/{id}", gr1Id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deliveryNoteRef").value("DN-PART-01"));

        mockMvc.perform(get("/api/v1/goods-receipts/purchase-order/{poId}", poId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        mockMvc.perform(get("/api/v1/goods-receipts").param("purchaseOrderId", String.valueOf(poId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        // Close PO only via business close endpoint
        mockMvc.perform(post("/api/v1/purchase-orders/{id}/close", poId)
                        .header("X-User", "proc.manager"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));

        // Further receipt against CLOSED PO must fail (422)
        mockMvc.perform(post("/api/v1/goods-receipts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new GoodsReceiptCreateRequest(
                                poId, null, "DN-LATE", null, null,
                                List.of(new GoodsReceiptItemRequest(item1Id, 1, null, null, null))))))
                .andExpect(status().isUnprocessableEntity());

        // Verify persistence and audit logs
        PurchaseOrder persistedPo = purchaseOrderRepository.findById(poId).orElseThrow();
        assertThat(persistedPo.getStatus()).isEqualTo(POStatus.CLOSED);
        assertThat(goodsReceiptRepository.findById(gr2Id)).isPresent();
        assertThat(auditLogRepository.findByEntityTypeAndEntityIdOrderByCreatedAtDesc("GOODS_RECEIPT", gr1Id))
                .isNotEmpty();
    }

    @Test
    void validatesZeroNegativeOverReceiveCancelledAndMissingPo() throws Exception {
        JsonNode issuedPo = createIssuedPo(false);
        long issuedPoId = issuedPo.get("id").asLong();
        long issuedItemId = issuedPo.get("items").get(0).get("id").asLong();
        long currentVersion = issuedPo.get("version").asLong();

        // Zero quantity fails bean validation (400)
        mockMvc.perform(post("/api/v1/goods-receipts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new GoodsReceiptCreateRequest(
                                issuedPoId, null, "DN-0", null, null,
                                List.of(new GoodsReceiptItemRequest(issuedItemId, 0, null, null, null))))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("items[0].quantityReceived"));

        // Negative quantity fails bean validation (400)
        mockMvc.perform(post("/api/v1/goods-receipts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new GoodsReceiptCreateRequest(
                                issuedPoId, null, "DN-NEG", null, null,
                                List.of(new GoodsReceiptItemRequest(issuedItemId, -3, null, null, null))))))
                .andExpect(status().isBadRequest());

        // Stale expected version returns 409 Conflict
        mockMvc.perform(post("/api/v1/goods-receipts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new GoodsReceiptCreateRequest(
                                issuedPoId, null, "DN-STALE", null, currentVersion + 99,
                                List.of(new GoodsReceiptItemRequest(issuedItemId, 1, null, null, null))))))
                .andExpect(status().isConflict());

        // Over-receiving fails business rule (422)
        mockMvc.perform(post("/api/v1/goods-receipts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new GoodsReceiptCreateRequest(
                                issuedPoId, null, "DN-OVER", null, null,
                                List.of(new GoodsReceiptItemRequest(issuedItemId, 10, null, null, null))))))
                .andExpect(status().isUnprocessableEntity());

        // Draft/Cancelled PO cannot receive goods
        JsonNode draftPo = createDraftPo();
        long draftPoId = draftPo.get("id").asLong();
        long draftItemId = draftPo.get("items").get(0).get("id").asLong();

        mockMvc.perform(post("/api/v1/purchase-orders/{id}/cancel", draftPoId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new POActionRequest("Cancelled by buyer", null))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        mockMvc.perform(post("/api/v1/goods-receipts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new GoodsReceiptCreateRequest(
                                draftPoId, null, "DN-CXL", null, null,
                                List.of(new GoodsReceiptItemRequest(draftItemId, 1, null, null, null))))))
                .andExpect(status().isUnprocessableEntity());

        // Missing PO returns 404
        mockMvc.perform(get("/api/v1/goods-receipts/purchase-order/999999/summary"))
                .andExpect(status().isNotFound());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void failedMultiItemReceiptRollsBackAllItemUpdatesAndReceiptCreation() throws Exception {
        JsonNode poJson = createIssuedPo(false);
        long poId = poJson.get("id").asLong();
        long item1Id = poJson.get("items").get(0).get("id").asLong();
        long item2Id = poJson.get("items").get(1).get("id").asLong();
        long reqId = poJson.get("requisitionId").asLong();

        try {
            // Item 1 valid (1 of 2), Item 2 over-receives (99 of 5) -> entire transaction must roll back
            GoodsReceiptCreateRequest invalidBatch = new GoodsReceiptCreateRequest(
                    poId,
                    Instant.now(),
                    "DN-ROLLBACK",
                    "Should roll back completely",
                    null,
                    List.of(
                            new GoodsReceiptItemRequest(item1Id, 1, 1, 0, "Valid item"),
                            new GoodsReceiptItemRequest(item2Id, 99, 99, 0, "Over-received item")
                    )
            );

            mockMvc.perform(post("/api/v1/goods-receipts")
                            .header("X-User", "proc.manager")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(invalidBatch)))
                    .andExpect(status().isUnprocessableEntity());

            PurchaseOrder unchangedPo = purchaseOrderRepository.findById(poId).orElseThrow();
            assertThat(unchangedPo.getStatus()).isEqualTo(POStatus.ISSUED);
            assertThat(goodsReceiptRepository.findByPurchaseOrderId(poId)).isEmpty();

            mockMvc.perform(get("/api/v1/goods-receipts/purchase-order/{poId}/summary", poId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalReceivedQuantity").value(0))
                    .andExpect(jsonPath("$.totalRemainingQuantity").value(7));
        } finally {
            List<GoodsReceipt> leftovers = goodsReceiptRepository.findByPurchaseOrderId(poId);
            goodsReceiptRepository.deleteAll(leftovers);
            purchaseOrderRepository.deleteById(poId);
            requisitionRepository.deleteById(reqId);
        }
    }

    private JsonNode createDraftPo() throws Exception {
        Long deptId = departmentRepository.findByCode("IT").orElseThrow().getId();
        Long catId = categoryRepository.findByCode("IT_HW").orElseThrow().getId();
        Long supId = supplierRepository.findBySupplierCode("SUP-1001").orElseThrow().getId();

        RequisitionRequest req = new RequisitionRequest(
                "GRN Integration Test Request",
                "Workstations and docks",
                deptId,
                catId,
                supId,
                "USD",
                LocalDate.now().plusDays(14),
                List.of(
                        new RequisitionItemRequest("Laptop", "16GB", 2, "EA", new BigDecimal("1500.00"), supId),
                        new RequisitionItemRequest("Dock", "USB-C", 5, "EA", new BigDecimal("300.00"), supId)
                )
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
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));

        MvcResult poRes = mockMvc.perform(post("/api/v1/purchase-orders")
                        .header("X-User", "proc.manager")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new PurchaseOrderCreateRequest(reqId, supId, "NET_30", "Bengaluru DC", null))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(poRes.getResponse().getContentAsString());
    }

    private JsonNode createIssuedPo(boolean acknowledge) throws Exception {
        JsonNode draft = createDraftPo();
        long poId = draft.get("id").asLong();

        MvcResult issuedRes = mockMvc.perform(post("/api/v1/purchase-orders/{id}/issue", poId)
                        .header("X-User", "proc.manager"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode current = objectMapper.readTree(issuedRes.getResponse().getContentAsString());

        if (acknowledge) {
            MvcResult ackRes = mockMvc.perform(post("/api/v1/purchase-orders/{id}/acknowledge", poId)
                            .header("X-User", "proc.manager")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(
                                    new POActionRequest(null, LocalDate.now().plusDays(7)))))
                    .andExpect(status().isOk())
                    .andReturn();
            current = objectMapper.readTree(ackRes.getResponse().getContentAsString());
        }
        return current;
    }
}
