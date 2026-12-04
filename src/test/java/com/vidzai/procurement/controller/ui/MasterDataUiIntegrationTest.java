package com.vidzai.procurement.controller.ui;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vidzai.procurement.dto.DepartmentRequest;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@WithMockUser(username = "admin", roles = {"ADMIN"})
class MasterDataUiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void masterDataPageRendersSeededDepartmentsCategoriesAndRules() throws Exception {
        mockMvc.perform(get("/ui/master-data"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Information Technology")))
                .andExpect(content().string(containsString("IT Hardware &amp; Infrastructure")))
                .andExpect(content().string(containsString("Standard Level 1 Approval")));

        mockMvc.perform(get("/ui/master-data").param("tab", "rules").param("q", "Level 3"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("High-Value Level 3 Executive Admin Approval")));
    }

    @Test
    void apiCreationReflectsInMasterDataUi() throws Exception {
        DepartmentRequest deptRequest = new DepartmentRequest(
                "RND",
                "Research & Development",
                "CC-9001",
                new BigDecimal("420000.00"),
                true
        );

        mockMvc.perform(post("/api/v1/departments")
                        .header("X-User", "admin")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(deptRequest)))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/ui/master-data").param("tab", "departments"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Research &amp; Development")))
                .andExpect(content().string(containsString("CC-9001")));
    }
}
