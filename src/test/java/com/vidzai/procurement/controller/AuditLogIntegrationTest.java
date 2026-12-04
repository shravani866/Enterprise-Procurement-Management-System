package com.vidzai.procurement.controller;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vidzai.procurement.dto.DepartmentRequest;
import com.vidzai.procurement.dto.LoginRequest;
import java.math.BigDecimal;
import java.time.LocalDate;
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
class AuditLogIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void auditLogApiFiltersByEntityActionActorIpAndDateRange() throws Exception {
        // Trigger a login and a department creation with explicit client IP headers
        mockMvc.perform(post("/api/v1/auth/login")
                        .header("X-Forwarded-For", "198.51.100.77")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest("auditor", "Procurement@123"))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/departments")
                        .with(user("admin").roles("ADMIN"))
                        .header("X-Real-IP", "192.0.2.55")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new DepartmentRequest(
                                "SEC", "Information Security", "CC-8001", new BigDecimal("200000.00"), true))))
                .andExpect(status().isCreated());

        // Filter by entityType=DEPARTMENT and action=CREATE as AUDITOR
        MvcResult deptAuditRes = mockMvc.perform(get("/api/v1/audit-logs")
                        .with(user("auditor").roles("AUDITOR"))
                        .param("entityType", "DEPARTMENT")
                        .param("action", "CREATE")
                        .param("actorUsername", "admin")
                        .param("startDate", LocalDate.now().minusDays(1).toString())
                        .param("endDate", LocalDate.now().plusDays(1).toString())
                        .param("q", "SEC"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].entityType").value("DEPARTMENT"))
                .andExpect(jsonPath("$.content[0].action").value("CREATE"))
                .andExpect(jsonPath("$.content[0].actorUsername").value("admin"))
                .andExpect(jsonPath("$.content[0].ipAddress").value("192.0.2.55"))
                .andReturn();

        long auditId = objectMapper.readTree(deptAuditRes.getResponse().getContentAsString())
                .get("content").get(0).get("id").asLong();

        // Single-item retrieval
        mockMvc.perform(get("/api/v1/audit-logs/{id}", auditId)
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(auditId))
                .andExpect(jsonPath("$.ipAddress").value("192.0.2.55"));

        // Filter by IP via free-text search
        mockMvc.perform(get("/api/v1/audit-logs")
                        .with(user("auditor").roles("AUDITOR"))
                        .param("action", "LOGIN")
                        .param("q", "198.51.100.77"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].actorUsername").value("auditor"));

        // Validation: startDate after endDate returns 422
        mockMvc.perform(get("/api/v1/audit-logs")
                        .with(user("auditor").roles("AUDITOR"))
                        .param("startDate", "2026-12-31")
                        .param("endDate", "2026-01-01"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422));

        // Missing audit log ID returns 404
        mockMvc.perform(get("/api/v1/audit-logs/999999")
                        .with(user("auditor").roles("AUDITOR")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void auditLogUiAndAuthorizationEnforceAuditorAndAdminAccess() throws Exception {
        mockMvc.perform(get("/ui/audit-logs")
                        .with(user("auditor").roles("AUDITOR"))
                        .param("entityType", "SYSTEM"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Immutable Audit Trail")))
                .andExpect(content().string(containsString("Initial master data seeded via Flyway V2 migration")));

        mockMvc.perform(get("/ui/audit-logs")
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Security &amp; Compliance Audit Logs")));

        mockMvc.perform(get("/ui/audit-logs")
                        .with(user("requester.it").roles("REQUESTER")))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/audit-logs")
                        .with(user("proc.manager").roles("PROCUREMENT_MANAGER")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }
}
