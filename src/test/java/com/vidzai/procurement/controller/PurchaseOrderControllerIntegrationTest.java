package com.vidzai.procurement.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vidzai.procurement.dto.ApprovalActionRequest;
import com.vidzai.procurement.dto.POActionRequest;
import com.vidzai.procurement.dto.PurchaseOrderCreateRequest;
import com.vidzai.procurement.dto.PurchaseOrderUpdateRequest;
import com.vidzai.procurement.dto.RequisitionItemRequest;
import com.vidzai.procurement.dto.RequisitionRequest;
import com.vidzai.procurement.entity.PurchaseOrder;
import com.vidzai.procurement.entity.enums.POStatus;
import com.vidzai.procurement.entity.enums.RequisitionStatus;
import com.vidzai.procurement.repository.DepartmentRepository;
import com.vidzai.procurement.repository.ProcurementCategoryRepository;
import com.vidzai.procurement.repository.PurchaseOrderRepository;
import com.vidzai.procurement.repository.PurchaseRequisitionRepository;
import com.vidzai.procurement.repository.SupplierRepository;
import java.math.BigDecimal;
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
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@WithMockUser(username = "proc.manager", roles = {"PROCUREMENT_MANAGER"})
class PurchaseOrderControllerIntegrationTest {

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
    private PurchaseRequisitionRepository requisitionRepository;
    @Autowired
    private PurchaseOrderRepository purchaseOrderRepository;

    @Test
    void generateUpdateIssueAcknowledgeAndAuditHistoryEndToEnd() throws Exception {
        long approvedReqId = createAndApproveRequisition();

        PurchaseOrderCreateRequest createReq = new PurchaseOrderCreateRequest(
                approvedReqId, null, "NET_30", "Bengaluru DC", LocalDate.now().plusDays(10));

        MvcResult poResult = mockMvc.perform(post("/api/v1/purchase-orders")
                        .header("X-User", "proc.manager")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createReq)))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.requisitionId").value(approvedReqId))
                .andExpect(jsonPath("$.totalAmount").value(4500.00))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andReturn();

        JsonNode poJson = objectMapper.readTree(poResult.getResponse().getContentAsString());
        long poId = poJson.get("id").asLong();

        // Source requisition should now be CONVERTED_TO_PO
        assertThat(requisitionRepository.findById(approvedReqId).orElseThrow().getStatus())
                .isEqualTo(RequisitionStatus.CONVERTED_TO_PO);

        // Duplicate PO generation from same requisition must fail (422)
        mockMvc.perform(post("/api/v1/purchase-orders/from-requisition/{reqId}", approvedReqId)
                        .header("X-User", "proc.manager"))
                .andExpect(status().isUnprocessableEntity());

        // Update draft details
        mockMvc.perform(put("/api/v1/purchase-orders/{id}", poId)
                        .header("X-User", "proc.manager")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new PurchaseOrderUpdateRequest(null, "NET_45", "Mumbai Hub", null))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentTerms").value("NET_45"))
                .andExpect(jsonPath("$.shippingAddress").value("Mumbai Hub"));

        // Issue PO -> ISSUED
        mockMvc.perform(post("/api/v1/purchase-orders/{id}/issue", poId)
                        .header("X-User", "proc.manager"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ISSUED"))
                .andExpect(jsonPath("$.issuedAt").isNotEmpty());

        // Acknowledge PO -> ACKNOWLEDGED
        LocalDate confirmedDate = LocalDate.now().plusDays(8);
        mockMvc.perform(post("/api/v1/purchase-orders/{id}/acknowledge", poId)
                        .header("X-User", "proc.manager")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new POActionRequest(null, confirmedDate))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACKNOWLEDGED"))
                .andExpect(jsonPath("$.acknowledgedAt").isNotEmpty());

        // List & Filter POs
        mockMvc.perform(get("/api/v1/purchase-orders").param("status", "ACKNOWLEDGED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + poId + ")]").isNotEmpty());

        // Audit history recorded CREATE, UPDATE, ISSUE_PO, ACKNOWLEDGE_PO
        mockMvc.perform(get("/api/v1/purchase-orders/{id}/history", poId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4));

        PurchaseOrder persisted = purchaseOrderRepository.findById(poId).orElseThrow();
        assertThat(persisted.getStatus()).isEqualTo(POStatus.ACKNOWLEDGED);
        assertThat(persisted.getItems()).hasSize(2);
    }

    @Test
    void cancellationValidationAndMissingPoHandling() throws Exception {
        long approvedReqId = createAndApproveRequisition();

        MvcResult poResult = mockMvc.perform(post("/api/v1/purchase-orders/from-requisition/{reqId}", approvedReqId)
                        .header("X-User", "proc.manager"))
                .andExpect(status().isCreated())
                .andReturn();
        long poId = objectMapper.readTree(poResult.getResponse().getContentAsString()).get("id").asLong();

        // Cancel without reason fails (422)
        mockMvc.perform(post("/api/v1/purchase-orders/{id}/cancel", poId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new POActionRequest("", null))))
                .andExpect(status().isUnprocessableEntity());

        // Valid cancel succeeds
        mockMvc.perform(post("/api/v1/purchase-orders/{id}/cancel", poId)
                        .header("X-User", "proc.manager")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new POActionRequest("Vendor discontinued model", null))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancellationReason").value("Vendor discontinued model"));

        // Invalid transition on CANCELLED PO
        mockMvc.perform(post("/api/v1/purchase-orders/{id}/issue", poId))
                .andExpect(status().isUnprocessableEntity());

        // Missing PO returns 404
        mockMvc.perform(get("/api/v1/purchase-orders/99999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    private long createAndApproveRequisition() throws Exception {
        Long deptId = departmentRepository.findByCode("IT").orElseThrow().getId();
        Long catId = categoryRepository.findByCode("IT_HW").orElseThrow().getId();
        Long supId = supplierRepository.findBySupplierCode("SUP-1001").orElseThrow().getId();

        RequisitionRequest req = new RequisitionRequest(
                "PO Generation Test Request",
                "Workstation batch",
                deptId,
                catId,
                supId,
                "USD",
                LocalDate.now().plusDays(12),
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

        return reqId;
    }
}
