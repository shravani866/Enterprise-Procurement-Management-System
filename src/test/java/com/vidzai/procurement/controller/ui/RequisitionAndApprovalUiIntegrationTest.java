package com.vidzai.procurement.controller.ui;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vidzai.procurement.dto.ApprovalActionRequest;
import com.vidzai.procurement.dto.RequisitionItemRequest;
import com.vidzai.procurement.dto.RequisitionRequest;
import com.vidzai.procurement.repository.DepartmentRepository;
import com.vidzai.procurement.repository.ProcurementCategoryRepository;
import com.vidzai.procurement.repository.SupplierRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class RequisitionAndApprovalUiIntegrationTest {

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
    void requisitionFormMyRequestsDetailInboxAndTimelineRenderAndConnectEndToEnd() throws Exception {
        // 1. Creation form renders DB-backed departments, categories, and active suppliers
        mockMvc.perform(get("/ui/requisitions/new")
                        .with(user("requester.it").roles("REQUESTER")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Information Technology")))
                .andExpect(content().string(containsString("IT Hardware &amp; Infrastructure")))
                .andExpect(content().string(containsString("Apex Enterprise Tech Pvt Ltd")));

        // 2. Create a $10,000 draft requisition via REST API (triggers 2-level approval upon submit)
        Long deptId = departmentRepository.findByCode("IT").orElseThrow().getId();
        Long catId = categoryRepository.findByCode("IT_HW").orElseThrow().getId();
        Long supId = supplierRepository.findBySupplierCode("SUP-1001").orElseThrow().getId();

        RequisitionRequest draftRequest = new RequisitionRequest(
                "Enterprise Blade Servers",
                "Capacity expansion for Q1",
                deptId,
                catId,
                supId,
                "USD",
                LocalDate.now().plusDays(15),
                List.of(new RequisitionItemRequest("Blade Server", "Dual Xeon", 2, "EA", new BigDecimal("5000.00"), supId))
        );

        MvcResult draftResult = mockMvc.perform(post("/api/v1/requisitions")
                        .with(user("requester.it").roles("REQUESTER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(draftRequest)))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode draftJson = objectMapper.readTree(draftResult.getResponse().getContentAsString());
        long reqId = draftJson.get("id").asLong();
        String reqNumber = draftJson.get("requisitionNumber").asText();

        // 3. My Requests & Edit page render for requester.it
        MockHttpSession session = new MockHttpSession();
        mockMvc.perform(post("/ui/switch-user")
                        .session(session)
                        .with(csrf())
                        .with(user("requester.it").roles("REQUESTER"))
                        .param("username", "requester.it")
                        .param("returnTo", "/ui/requisitions"))
                .andExpect(status().is3xxRedirection());

        mockMvc.perform(get("/ui/requisitions").session(session).param("mine", "true"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(reqNumber)))
                .andExpect(content().string(containsString("Enterprise Blade Servers")));

        mockMvc.perform(get("/ui/requisitions/{id}/edit", reqId).session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Blade Server")));

        // 4. Submit requisition -> Level 1 pending for approver.it
        MvcResult submitResult = mockMvc.perform(post("/api/v1/requisitions/{id}/submit", reqId)
                        .with(user("requester.it").roles("REQUESTER")))
                .andExpect(status().isOk())
                .andReturn();

        long step1Id = objectMapper.readTree(submitResult.getResponse().getContentAsString())
                .get("approvalSteps").get(0).get("id").asLong();

        // Edit page should now redirect since PENDING_APPROVAL is not editable
        mockMvc.perform(get("/ui/requisitions/{id}/edit", reqId).session(session))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/ui/requisitions/" + reqId));

        // 5. Switch active demo user to approver.it and check Pending My Approval inbox + Detail Timeline
        mockMvc.perform(post("/ui/switch-user")
                        .session(session)
                        .with(csrf())
                        .param("username", "approver.it")
                        .param("returnTo", "/ui/approvals"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/ui/approvals"));

        mockMvc.perform(get("/ui/approvals").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(reqNumber)))
                .andExpect(content().string(containsString("Enterprise Blade Servers")));

        mockMvc.perform(get("/ui/requisitions/{id}", reqId).session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Action Required: Level 1")))
                .andExpect(content().string(containsString("Approval Timeline")))
                .andExpect(content().string(containsString("Level 2")));

        // 6. Approve Level 1 -> timeline reflects approval & Level 2 moves to proc.manager inbox
        mockMvc.perform(post("/api/v1/approvals/{stepId}/approve", step1Id)
                        .with(user("approver.it").roles("APPROVER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ApprovalActionRequest("L1 verified"))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/ui/requisitions/{id}", reqId).session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("L1 verified")))
                .andExpect(content().string(containsString("APPROVED")));

        mockMvc.perform(post("/ui/switch-user")
                        .session(session)
                        .with(csrf())
                        .param("username", "proc.manager")
                        .param("returnTo", "/ui/approvals"))
                .andExpect(status().is3xxRedirection());
        mockMvc.perform(get("/ui/approvals").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(reqNumber)))
                .andExpect(content().string(containsString("PROCUREMENT_MANAGER")));
    }

    @Test
    void missingRequisitionRedirectsToList() throws Exception {
        mockMvc.perform(get("/ui/requisitions/99999")
                        .with(user("requester.it").roles("REQUESTER")))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/ui/requisitions"));
    }
}
