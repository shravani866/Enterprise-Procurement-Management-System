package com.vidzai.procurement.controller.ui;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.vidzai.procurement.repository.SupplierRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@WithMockUser(username = "supplier.mgr", roles = {"SUPPLIER_MANAGER"})
class SupplierUiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private SupplierRepository supplierRepository;

    @Test
    void supplierListingAndFiltersRenderCleanly() throws Exception {
        mockMvc.perform(get("/ui/suppliers"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Apex Enterprise Tech Pvt Ltd")))
                .andExpect(content().string(containsString("Metro Workspace Solutions")));

        mockMvc.perform(get("/ui/suppliers").param("status", "ACTIVE").param("q", "Apex"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("SUP-1001")));
    }

    @Test
    void supplierRegistrationAndDetailPagesRenderCleanly() throws Exception {
        mockMvc.perform(get("/ui/suppliers/new"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Register New Supplier")))
                .andExpect(content().string(containsString("/api/v1/suppliers")));

        Long supplierId = supplierRepository.findBySupplierCode("SUP-1001").orElseThrow().getId();
        mockMvc.perform(get("/ui/suppliers/{id}", supplierId))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Apex Enterprise Tech Pvt Ltd")))
                .andExpect(content().string(containsString("ISO_27001")))
                .andExpect(content().string(containsString("Compliance Documents")));

        mockMvc.perform(get("/ui/suppliers/99999"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/ui/suppliers"));
    }
}
