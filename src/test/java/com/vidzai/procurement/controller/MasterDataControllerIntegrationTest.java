package com.vidzai.procurement.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vidzai.procurement.dto.ApprovalRuleRequest;
import com.vidzai.procurement.dto.CategoryRequest;
import com.vidzai.procurement.dto.DepartmentRequest;
import com.vidzai.procurement.entity.ApprovalRule;
import com.vidzai.procurement.entity.Department;
import com.vidzai.procurement.entity.ProcurementCategory;
import com.vidzai.procurement.entity.enums.RoleName;
import com.vidzai.procurement.repository.ApprovalRuleRepository;
import com.vidzai.procurement.repository.AuditLogRepository;
import com.vidzai.procurement.repository.DepartmentRepository;
import com.vidzai.procurement.repository.ProcurementCategoryRepository;
import java.math.BigDecimal;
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
@WithMockUser(username = "admin", roles = {"ADMIN"})
class MasterDataControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private DepartmentRepository departmentRepository;

    @Autowired
    private ProcurementCategoryRepository categoryRepository;

    @Autowired
    private ApprovalRuleRepository approvalRuleRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Test
    void departmentCrudValidationAndPersistence() throws Exception {
        mockMvc.perform(get("/api/v1/departments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4));

        DepartmentRequest createRequest = new DepartmentRequest(
                "MKT",
                "Marketing",
                "CC-5001",
                new BigDecimal("300000.00"),
                true
        );

        MvcResult createResult = mockMvc.perform(post("/api/v1/departments")
                        .header("X-User", "admin")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createRequest)))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.code").value("MKT"))
                .andExpect(jsonPath("$.annualBudget").value(300000.00))
                .andExpect(jsonPath("$.remainingBudget").value(300000.00))
                .andReturn();

        long deptId = objectMapper.readTree(createResult.getResponse().getContentAsString()).get("id").asLong();

        DepartmentRequest updateRequest = new DepartmentRequest(
                "MKT",
                "Global Marketing",
                "CC-5002",
                new BigDecimal("350000.00"),
                true
        );

        mockMvc.perform(put("/api/v1/departments/{id}", deptId)
                        .header("X-User", "admin")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Global Marketing"))
                .andExpect(jsonPath("$.costCenter").value("CC-5002"));

        Department persisted = departmentRepository.findById(deptId).orElseThrow();
        assertThat(persisted.getName()).isEqualTo("Global Marketing");
        assertThat(persisted.getAnnualBudget()).isEqualByComparingTo("350000.00");
        assertThat(auditLogRepository.findByEntityTypeAndEntityIdOrderByCreatedAtDesc("DEPARTMENT", deptId))
                .hasSize(2);

        // Validation error (400 Bad Request)
        DepartmentRequest invalidDept = new DepartmentRequest("", "", "", new BigDecimal("-10.00"), true);
        mockMvc.perform(post("/api/v1/departments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidDept)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.fieldErrors").isNotEmpty());

        // Duplicate code (422 Unprocessable Entity)
        DepartmentRequest duplicateDept = new DepartmentRequest("IT", "Duplicate IT", "CC-9999", new BigDecimal("1000.00"), true);
        mockMvc.perform(post("/api/v1/departments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(duplicateDept)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422));

        // Missing ID (404 Not Found)
        mockMvc.perform(put("/api/v1/departments/99999")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateRequest)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void categoryCrudActivationValidationAndPersistence() throws Exception {
        mockMvc.perform(get("/api/v1/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4));

        Long parentId = categoryRepository.findByCode("IT_HW").orElseThrow().getId();

        CategoryRequest createRequest = new CategoryRequest(
                "IT_LAPTOPS",
                "Enterprise Laptops",
                "Developer and corporate laptops",
                parentId,
                true
        );

        MvcResult createResult = mockMvc.perform(post("/api/v1/categories")
                        .header("X-User", "admin")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createRequest)))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.code").value("IT_LAPTOPS"))
                .andExpect(jsonPath("$.parentCategoryId").value(parentId))
                .andExpect(jsonPath("$.active").value(true))
                .andReturn();

        long categoryId = objectMapper.readTree(createResult.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(patch("/api/v1/categories/{id}/active", categoryId)
                        .param("active", "false")
                        .header("X-User", "admin"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        ProcurementCategory deactivated = categoryRepository.findById(categoryId).orElseThrow();
        assertThat(deactivated.isActive()).isFalse();

        mockMvc.perform(patch("/api/v1/categories/{id}/active", categoryId)
                        .param("active", "true")
                        .header("X-User", "admin"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));

        assertThat(categoryRepository.findById(categoryId).orElseThrow().isActive()).isTrue();

        // Validation error (400 Bad Request)
        CategoryRequest invalidCat = new CategoryRequest("", "", null, null, true);
        mockMvc.perform(post("/api/v1/categories")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidCat)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        // Duplicate code (422)
        CategoryRequest duplicateCat = new CategoryRequest("IT_HW", "Duplicate HW", null, null, true);
        mockMvc.perform(post("/api/v1/categories")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(duplicateCat)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422));

        // Missing parent / category ID (404)
        CategoryRequest missingParent = new CategoryRequest("NEW_CAT", "New Cat", null, 99999L, true);
        mockMvc.perform(post("/api/v1/categories")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(missingParent)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        mockMvc.perform(patch("/api/v1/categories/99999/active").param("active", "false"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void approvalRuleCrudValidationAndPersistence() throws Exception {
        mockMvc.perform(get("/api/v1/approval-rules"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(5));

        Long deptId = departmentRepository.findByCode("IT").orElseThrow().getId();
        Long catId = categoryRepository.findByCode("IT_SW").orElseThrow().getId();

        ApprovalRuleRequest createRequest = new ApprovalRuleRequest(
                "IT Software L1 Fast-Track",
                deptId,
                catId,
                new BigDecimal("0.00"),
                new BigDecimal("2500.00"),
                1,
                RoleName.APPROVER,
                RoleName.PROCUREMENT_MANAGER,
                12,
                true
        );

        MvcResult createResult = mockMvc.perform(post("/api/v1/approval-rules")
                        .header("X-User", "admin")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createRequest)))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.name").value("IT Software L1 Fast-Track"))
                .andExpect(jsonPath("$.departmentId").value(deptId))
                .andExpect(jsonPath("$.categoryId").value(catId))
                .andExpect(jsonPath("$.slaHours").value(12))
                .andReturn();

        JsonNode createdJson = objectMapper.readTree(createResult.getResponse().getContentAsString());
        long ruleId = createdJson.get("id").asLong();

        ApprovalRuleRequest updateRequest = new ApprovalRuleRequest(
                "IT Software L1 Updated",
                deptId,
                catId,
                new BigDecimal("0.00"),
                new BigDecimal("4000.00"),
                1,
                RoleName.PROCUREMENT_MANAGER,
                RoleName.ADMIN,
                24,
                true
        );

        mockMvc.perform(put("/api/v1/approval-rules/{id}", ruleId)
                        .header("X-User", "admin")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("IT Software L1 Updated"))
                .andExpect(jsonPath("$.approverRole").value("PROCUREMENT_MANAGER"))
                .andExpect(jsonPath("$.slaHours").value(24));

        mockMvc.perform(patch("/api/v1/approval-rules/{id}/active", ruleId)
                        .param("active", "false")
                        .header("X-User", "admin"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        ApprovalRule persisted = approvalRuleRepository.findById(ruleId).orElseThrow();
        assertThat(persisted.getName()).isEqualTo("IT Software L1 Updated");
        assertThat(persisted.isActive()).isFalse();
        assertThat(auditLogRepository.findByEntityTypeAndEntityIdOrderByCreatedAtDesc("APPROVAL_RULE", ruleId))
                .hasSize(3);

        // Bean validation error (400 Bad Request: levelOrder < 1, slaHours < 1)
        ApprovalRuleRequest invalidRule = new ApprovalRuleRequest(
                "",
                null,
                null,
                new BigDecimal("0.00"),
                null,
                0,
                RoleName.APPROVER,
                null,
                0,
                true
        );
        mockMvc.perform(post("/api/v1/approval-rules")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidRule)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.fieldErrors").isNotEmpty());

        // Business rule violation: maxAmount < minAmount (422)
        ApprovalRuleRequest invalidRange = new ApprovalRuleRequest(
                "Invalid Range",
                null,
                null,
                new BigDecimal("5000.00"),
                new BigDecimal("1000.00"),
                1,
                RoleName.APPROVER,
                null,
                24,
                true
        );
        mockMvc.perform(post("/api/v1/approval-rules")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidRange)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422));

        // Missing ID (404)
        mockMvc.perform(put("/api/v1/approval-rules/99999")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateRequest)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }
}
