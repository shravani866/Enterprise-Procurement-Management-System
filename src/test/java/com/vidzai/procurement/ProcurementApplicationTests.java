package com.vidzai.procurement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.vidzai.procurement.repository.ApprovalRuleRepository;
import com.vidzai.procurement.repository.DepartmentRepository;
import com.vidzai.procurement.repository.ProcurementCategoryRepository;
import com.vidzai.procurement.repository.RoleRepository;
import com.vidzai.procurement.repository.SupplierRepository;
import com.vidzai.procurement.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProcurementApplicationTests {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private RoleRepository roleRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private DepartmentRepository departmentRepository;
    @Autowired
    private ProcurementCategoryRepository categoryRepository;
    @Autowired
    private SupplierRepository supplierRepository;
    @Autowired
    private ApprovalRuleRepository approvalRuleRepository;

    @Test
    void contextLoadsAndFlywaySeedDataIsPresent() {
        assertThat(roleRepository.count()).isEqualTo(6);
        assertThat(userRepository.count()).isEqualTo(6);
        assertThat(departmentRepository.count()).isEqualTo(4);
        assertThat(categoryRepository.count()).isEqualTo(4);
        assertThat(supplierRepository.count()).isEqualTo(3);
        assertThat(approvalRuleRepository.count()).isEqualTo(5);
    }

    @Test
    void healthEndpointReturnsUpAndSeededCounts() throws Exception {
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.seededCounts.roles").value(6))
                .andExpect(jsonPath("$.seededCounts.users").value(6))
                .andExpect(jsonPath("$.seededCounts.suppliers").value(3));
    }

    @Test
    void openApiAndProtectedLandingPageEnforceSecurity() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("Enterprise Procurement System API"));

        mockMvc.perform(get("/login"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));

        mockMvc.perform(get("/").with(user("requester.it").roles("REQUESTER")))
                .andExpect(status().isOk());
    }
}
