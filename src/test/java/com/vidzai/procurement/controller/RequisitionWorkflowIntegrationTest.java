package com.vidzai.procurement.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vidzai.procurement.dto.ApprovalActionRequest;
import com.vidzai.procurement.dto.ReassignmentRequest;
import com.vidzai.procurement.dto.RequisitionItemRequest;
import com.vidzai.procurement.dto.RequisitionRequest;
import com.vidzai.procurement.entity.ApprovalStep;
import com.vidzai.procurement.entity.PurchaseRequisition;
import com.vidzai.procurement.entity.enums.ApprovalStepStatus;
import com.vidzai.procurement.entity.enums.RequisitionStatus;
import com.vidzai.procurement.repository.ApprovalStepRepository;
import com.vidzai.procurement.repository.DepartmentRepository;
import com.vidzai.procurement.repository.ProcurementCategoryRepository;
import com.vidzai.procurement.repository.PurchaseRequisitionRepository;
import com.vidzai.procurement.repository.SupplierRepository;
import com.vidzai.procurement.repository.UserRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class RequisitionWorkflowIntegrationTest {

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
    private UserRepository userRepository;
    @Autowired
    private PurchaseRequisitionRepository requisitionRepository;
    @Autowired
    private ApprovalStepRepository approvalStepRepository;

    @Test
    void multiLevelApprovalProgressionEndToEnd() throws Exception {
        long reqId = createDraftRequisition("Cloud Infrastructure Upgrade", new BigDecimal("12000.00"));

        // Submit and route: 12,000 matches seeded Level 1 (APPROVER) + Level 2 (PROCUREMENT_MANAGER)
        MvcResult submitResult = mockMvc.perform(post("/api/v1/requisitions/{id}/submit", reqId)
                        .with(user("requester.it").roles("REQUESTER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andExpect(jsonPath("$.approvalSteps.length()").value(2))
                .andExpect(jsonPath("$.approvalSteps[0].requiredRole").value("APPROVER"))
                .andExpect(jsonPath("$.approvalSteps[1].requiredRole").value("PROCUREMENT_MANAGER"))
                .andReturn();

        JsonNode submitJson = objectMapper.readTree(submitResult.getResponse().getContentAsString());
        long step1Id = submitJson.get("approvalSteps").get(0).get("id").asLong();
        long step2Id = submitJson.get("approvalSteps").get(1).get("id").asLong();

        // approver.it sees step 1 in pending inbox; proc.manager does NOT see step 2 yet
        mockMvc.perform(get("/api/v1/approvals/pending").with(user("approver.it").roles("APPROVER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.stepId == " + step1Id + ")]").isNotEmpty());

        mockMvc.perform(get("/api/v1/approvals/pending").with(user("proc.manager").roles("PROCUREMENT_MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.stepId == " + step2Id + ")]").isEmpty());

        // Approve level 1
        mockMvc.perform(post("/api/v1/approvals/{stepId}/approve", step1Id)
                        .with(user("approver.it").roles("APPROVER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ApprovalActionRequest("L1 approved"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andExpect(jsonPath("$.approvalSteps[0].status").value("APPROVED"));

        // Duplicate approval on step 1 fails (422)
        mockMvc.perform(post("/api/v1/approvals/{stepId}/approve", step1Id)
                        .with(user("approver.it").roles("APPROVER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ApprovalActionRequest("Duplicate"))))
                .andExpect(status().isUnprocessableEntity());

        // Now proc.manager sees step 2 and approves it -> APPROVED
        mockMvc.perform(get("/api/v1/approvals/pending").with(user("proc.manager").roles("PROCUREMENT_MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.stepId == " + step2Id + ")]").isNotEmpty());

        mockMvc.perform(post("/api/v1/approvals/{stepId}/approve", step2Id)
                        .with(user("proc.manager").roles("PROCUREMENT_MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ApprovalActionRequest("Final approval"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.approvedAt").isNotEmpty());

        PurchaseRequisition persisted = requisitionRepository.findById(reqId).orElseThrow();
        assertThat(persisted.getStatus()).isEqualTo(RequisitionStatus.APPROVED);
    }

    @Test
    void returnForChangesEditResubmitAndRejectFlow() throws Exception {
        long reqId = createDraftRequisition("Laptop Refresh", new BigDecimal("3000.00"));

        MvcResult submitResult = mockMvc.perform(post("/api/v1/requisitions/{id}/submit", reqId)
                        .with(user("requester.it").roles("REQUESTER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvalSteps.length()").value(1))
                .andReturn();

        long stepId = objectMapper.readTree(submitResult.getResponse().getContentAsString())
                .get("approvalSteps").get(0).get("id").asLong();

        // Return for changes
        mockMvc.perform(post("/api/v1/approvals/{stepId}/return-for-changes", stepId)
                        .with(user("approver.it").roles("APPROVER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ApprovalActionRequest("Specify model specs"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RETURNED_FOR_CHANGES"));

        // Requester edits and resubmits
        Long deptId = departmentRepository.findByCode("IT").orElseThrow().getId();
        Long catId = categoryRepository.findByCode("IT_HW").orElseThrow().getId();
        Long supId = supplierRepository.findBySupplierCode("SUP-1001").orElseThrow().getId();

        RequisitionRequest updated = new RequisitionRequest(
                "Laptop Refresh - Revised",
                "Added exact specs",
                deptId,
                catId,
                supId,
                "USD",
                LocalDate.now().plusDays(14),
                List.of(new RequisitionItemRequest("ThinkPad X1", "32GB / 1TB SSD", 2, "EA", new BigDecimal("1800.00"), supId))
        );

        mockMvc.perform(put("/api/v1/requisitions/{id}", reqId)
                        .with(user("requester.it").roles("REQUESTER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updated)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalAmount").value(3600.00));

        MvcResult resubmitResult = mockMvc.perform(post("/api/v1/requisitions/{id}/submit", reqId)
                        .with(user("requester.it").roles("REQUESTER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andReturn();

        long newStepId = objectMapper.readTree(resubmitResult.getResponse().getContentAsString())
                .get("approvalSteps").get(0).get("id").asLong();

        // Reject on resubmission
        mockMvc.perform(post("/api/v1/approvals/{stepId}/reject", newStepId)
                        .with(user("approver.it").roles("APPROVER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ApprovalActionRequest("Deferred to next quarter"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));

        mockMvc.perform(get("/api/v1/requisitions/{id}/approval-steps", reqId)
                        .with(user("requester.it").roles("REQUESTER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("REJECTED"));
    }

    @Test
    void reassignmentAndTimeoutEscalationEndpoints() throws Exception {
        long reqId = createDraftRequisition("Security Audit Tooling", new BigDecimal("4000.00"));

        MvcResult submitResult = mockMvc.perform(post("/api/v1/requisitions/{id}/submit", reqId)
                        .with(user("requester.it").roles("REQUESTER")))
                .andExpect(status().isOk())
                .andReturn();

        long stepId = objectMapper.readTree(submitResult.getResponse().getContentAsString())
                .get("approvalSteps").get(0).get("id").asLong();
        Long managerId = userRepository.findByUsername("proc.manager").orElseThrow().getId();

        // Reassign step to proc.manager
        mockMvc.perform(post("/api/v1/approvals/{stepId}/reassign", stepId)
                        .with(user("admin").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ReassignmentRequest(managerId, "Delegated"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvalSteps[0].status").value("REASSIGNED"))
                .andExpect(jsonPath("$.approvalSteps[0].assignedApproverUsername").value("proc.manager"));

        // Force dueAt into the past and run timeout processor
        ApprovalStep step = approvalStepRepository.findById(stepId).orElseThrow();
        step.setDueAt(Instant.now().minus(1, ChronoUnit.HOURS));
        approvalStepRepository.saveAndFlush(step);

        mockMvc.perform(post("/api/v1/approvals/process-timeouts")
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.processedCount").value(1));

        ApprovalStep escalated = approvalStepRepository.findById(stepId).orElseThrow();
        assertThat(escalated.getStatus()).isEqualTo(ApprovalStepStatus.ESCALATED);
        assertThat(escalated.getDueAt()).isNull();
    }

    private long createDraftRequisition(String title, BigDecimal unitPrice) throws Exception {
        Long deptId = departmentRepository.findByCode("IT").orElseThrow().getId();
        Long catId = categoryRepository.findByCode("IT_HW").orElseThrow().getId();
        Long supId = supplierRepository.findBySupplierCode("SUP-1001").orElseThrow().getId();

        RequisitionRequest req = new RequisitionRequest(
                title,
                "Integration test requisition",
                deptId,
                catId,
                supId,
                "USD",
                LocalDate.now().plusDays(7),
                List.of(new RequisitionItemRequest("Equipment", "Standard unit", 1, "EA", unitPrice, supId))
        );

        MvcResult result = mockMvc.perform(post("/api/v1/requisitions")
                        .with(user("requester.it").roles("REQUESTER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andReturn();

        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }
}
