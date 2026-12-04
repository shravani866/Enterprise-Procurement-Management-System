package com.vidzai.procurement.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vidzai.procurement.dto.DepartmentRequest;
import com.vidzai.procurement.dto.LoginRequest;
import com.vidzai.procurement.dto.RequisitionItemRequest;
import com.vidzai.procurement.dto.RequisitionRequest;
import com.vidzai.procurement.dto.SupplierRequest;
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
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class RbacSecurityIntegrationTest {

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
    void unauthenticatedRequestsEnforceJson401OnApiAndLoginRedirectOnUi() throws Exception {
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/requisitions"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        mockMvc.perform(get("/api/v1/audit-logs"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        mockMvc.perform(get("/ui/requisitions"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));

        mockMvc.perform(get("/ui/audit-logs"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
    }

    @Test
    void allSixRolesEnforceMethodAndRouteAuthorization() throws Exception {
        String adminToken = login("admin");
        String procManagerToken = login("proc.manager");
        String approverToken = login("approver.it");
        String requesterToken = login("requester.it");
        String supplierMgrToken = login("supplier.mgr");
        String auditorToken = login("auditor");

        Long deptId = departmentRepository.findByCode("IT").orElseThrow().getId();
        Long catId = categoryRepository.findByCode("IT_HW").orElseThrow().getId();
        Long supId = supplierRepository.findBySupplierCode("SUP-1001").orElseThrow().getId();

        DepartmentRequest deptPayload = new DepartmentRequest(
                "LEG", "Legal", "CC-7001", new BigDecimal("100000.00"), true);
        SupplierRequest supplierPayload = new SupplierRequest(
                "SUP-9901", "RBAC Test Vendor", "TAX-IN-556677", "Alex",
                "alex@rbacvendor.example.com", null, null, "India", null);
        RequisitionRequest reqPayload = new RequisitionRequest(
                "RBAC Req", "Role test", deptId, catId, supId, "USD",
                LocalDate.now().plusDays(10),
                List.of(new RequisitionItemRequest("Monitor", "4K", 1, "EA", new BigDecimal("400.00"), supId)));

        // ADMIN: Master data write & audit logs allowed
        mockMvc.perform(post("/api/v1/departments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(deptPayload)))
                .andExpect(status().isCreated());
        mockMvc.perform(get("/api/v1/audit-logs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk());

        // PROCUREMENT_MANAGER: Analytics, approvals, PO/GR allowed; Master Data write, Supplier write, Audit Logs denied
        mockMvc.perform(get("/api/v1/analytics/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + procManagerToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/ui/approvals")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + procManagerToken))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/departments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + procManagerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(deptPayload)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/audit-logs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + procManagerToken))
                .andExpect(status().isForbidden());

        // APPROVER: Pending approvals & requisition creation allowed; analytics & timeout processing denied
        mockMvc.perform(get("/api/v1/approvals/pending")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + approverToken))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/approvals/process-timeouts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + approverToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/ui/analytics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + approverToken))
                .andExpect(status().isForbidden());

        // REQUESTER: Requisition creation allowed; approvals, supplier creation, PO creation, audit logs denied
        mockMvc.perform(post("/api/v1/requisitions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + requesterToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reqPayload)))
                .andExpect(status().isCreated());
        mockMvc.perform(get("/api/v1/approvals/pending")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + requesterToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/ui/suppliers/new")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + requesterToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/purchase-orders/from-requisition/1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + requesterToken))
                .andExpect(status().isForbidden());

        // SUPPLIER_MANAGER: Supplier creation & UI allowed; requisition creation & audit logs denied
        mockMvc.perform(get("/ui/suppliers/new")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + supplierMgrToken))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/suppliers")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + supplierMgrToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(supplierPayload)))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/v1/requisitions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + supplierMgrToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reqPayload)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/audit-logs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + supplierMgrToken))
                .andExpect(status().isForbidden());

        // AUDITOR: Read-only audit logs, analytics, reports, and procurement lists allowed; all mutations denied
        mockMvc.perform(get("/api/v1/audit-logs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + auditorToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/ui/audit-logs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + auditorToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/analytics/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + auditorToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/suppliers")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + auditorToken))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/requisitions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + auditorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reqPayload)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/suppliers")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + auditorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(supplierPayload)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/ui/requisitions/new")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + auditorToken))
                .andExpect(status().isForbidden());
    }

    private String login(String username) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest(username, "Procurement@123"))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("token").asText();
    }
}
