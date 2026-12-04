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
import com.vidzai.procurement.dto.ComplianceDocRequest;
import com.vidzai.procurement.dto.SupplierRatingRequest;
import com.vidzai.procurement.dto.SupplierRequest;
import com.vidzai.procurement.dto.SupplierStatusActionRequest;
import com.vidzai.procurement.entity.Supplier;
import com.vidzai.procurement.entity.enums.SupplierStatus;
import com.vidzai.procurement.repository.AuditLogRepository;
import com.vidzai.procurement.repository.SupplierRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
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
@WithMockUser(username = "supplier.mgr", roles = {"SUPPLIER_MANAGER"})
class SupplierControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private SupplierRepository supplierRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Test
    void listAndGetSeededSuppliers() throws Exception {
        mockMvc.perform(get("/api/v1/suppliers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3));

        mockMvc.perform(get("/api/v1/suppliers").param("status", "ACTIVE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        mockMvc.perform(get("/api/v1/suppliers/99999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void registerRetrieveUpdateAndVerifyPersistence() throws Exception {
        SupplierRequest createRequest = new SupplierRequest(
                "SUP-IT-201",
                "Kaveri Components Pvt Ltd",
                "29ABCDE1234F1Z5",
                "Nikhil Verma",
                "nikhil@kaveri.example.com",
                "+91-80-55551111",
                "Peenya Industrial Area, Bengaluru",
                "India",
                "GSTIN uploaded"
        );

        MvcResult createResult = mockMvc.perform(post("/api/v1/suppliers")
                        .header("X-User", "supplier.mgr")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createRequest)))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.supplierCode").value("SUP-IT-201"))
                .andExpect(jsonPath("$.taxId").value("29ABCDE1234F1Z5"))
                .andExpect(jsonPath("$.status").value("PENDING_VALIDATION"))
                .andExpect(jsonPath("$.complianceVerified").value(false))
                .andReturn();

        JsonNode createdJson = objectMapper.readTree(createResult.getResponse().getContentAsString());
        long supplierId = createdJson.get("id").asLong();

        mockMvc.perform(get("/api/v1/suppliers/{id}", supplierId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Kaveri Components Pvt Ltd"));

        SupplierRequest updateRequest = new SupplierRequest(
                "SUP-IT-201",
                "Kaveri Precision Components Pvt Ltd",
                "29ABCDE1234F1Z5",
                "Nikhil Verma",
                "procurement@kaveri.example.com",
                "+91-80-55552222",
                "Peenya Phase 2, Bengaluru",
                "India",
                "GSTIN and PAN uploaded"
        );

        mockMvc.perform(put("/api/v1/suppliers/{id}", supplierId)
                        .header("X-User", "supplier.mgr")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Kaveri Precision Components Pvt Ltd"))
                .andExpect(jsonPath("$.contactEmail").value("procurement@kaveri.example.com"));

        Supplier persisted = supplierRepository.findById(supplierId).orElseThrow();
        assertThat(persisted.getName()).isEqualTo("Kaveri Precision Components Pvt Ltd");
        assertThat(persisted.getStatus()).isEqualTo(SupplierStatus.PENDING_VALIDATION);
        assertThat(auditLogRepository.findByEntityTypeAndEntityIdOrderByCreatedAtDesc("SUPPLIER", supplierId))
                .hasSize(2);
    }

    @Test
    void invalidGstAndDuplicateSupplierValidation() throws Exception {
        SupplierRequest invalidGstRequest = new SupplierRequest(
                "SUP-IT-BAD",
                "Invalid Tax Supplier",
                "INVALID-TAX",
                "Test Contact",
                "bad@example.com",
                null,
                null,
                "India",
                null
        );

        mockMvc.perform(post("/api/v1/suppliers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidGstRequest)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("taxId"));

        SupplierRequest duplicateCodeRequest = new SupplierRequest(
                "SUP-1001",
                "Duplicate Code Co",
                "27AABCU9603R1ZM",
                "Test Contact",
                "dup@example.com",
                null,
                null,
                "India",
                null
        );

        mockMvc.perform(post("/api/v1/suppliers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(duplicateCodeRequest)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422));

        SupplierRequest duplicateTaxRequest = new SupplierRequest(
                "SUP-IT-DUPTAX",
                "Duplicate Tax Co",
                "TAX-IN-998811",
                "Test Contact",
                "duptax@example.com",
                null,
                null,
                "India",
                null
        );

        mockMvc.perform(post("/api/v1/suppliers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(duplicateTaxRequest)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422));
    }

    @Test
    void complianceVerificationAndActivationSuspendBlacklistFlow() throws Exception {
        long supplierId = registerSampleSupplier("SUP-IT-301", "27AABCU9603R1ZM");

        // Activation must fail before compliance verification
        mockMvc.perform(post("/api/v1/suppliers/{id}/status", supplierId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new SupplierStatusActionRequest(SupplierStatus.ACTIVE, "Ready"))))
                .andExpect(status().isUnprocessableEntity());

        // Upload compliance doc (unverified initially)
        ComplianceDocRequest docRequest = new ComplianceDocRequest(
                "GST_CERT",
                "GST-27-8899",
                "https://docs.example.com/gst.pdf",
                LocalDate.of(2025, 4, 1),
                LocalDate.of(2028, 3, 31),
                false,
                "Submitted by vendor"
        );

        MvcResult docResult = mockMvc.perform(post("/api/v1/suppliers/{id}/compliance-docs", supplierId)
                        .header("X-User", "supplier.mgr")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(docRequest)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.complianceVerified").value(false))
                .andExpect(jsonPath("$.complianceDocs.length()").value(1))
                .andReturn();

        long docId = objectMapper.readTree(docResult.getResponse().getContentAsString())
                .get("complianceDocs").get(0).get("id").asLong();

        // Verify compliance doc
        mockMvc.perform(post("/api/v1/suppliers/{id}/compliance-docs/{docId}/verify", supplierId, docId)
                        .header("X-User", "supplier.mgr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.complianceVerified").value(true))
                .andExpect(jsonPath("$.complianceDocs[0].verified").value(true));

        // Activate supplier
        mockMvc.perform(post("/api/v1/suppliers/{id}/status", supplierId)
                        .header("X-User", "supplier.mgr")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new SupplierStatusActionRequest(SupplierStatus.ACTIVE, "Compliance verified"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        // Update performance rating
        mockMvc.perform(patch("/api/v1/suppliers/{id}/rating", supplierId)
                        .header("X-User", "supplier.mgr")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new SupplierRatingRequest(new BigDecimal("4.60"), new BigDecimal("95.00")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rating").value(4.6))
                .andExpect(jsonPath("$.onTimeDeliveryRate").value(95.0));

        // Suspend then blacklist supplier
        mockMvc.perform(post("/api/v1/suppliers/{id}/status", supplierId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new SupplierStatusActionRequest(SupplierStatus.SUSPENDED, "SLA breach"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"));

        mockMvc.perform(post("/api/v1/suppliers/{id}/status", supplierId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new SupplierStatusActionRequest(SupplierStatus.BLACKLISTED, "Repeated audit failure"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BLACKLISTED"));

        // Blacklisted is terminal
        mockMvc.perform(post("/api/v1/suppliers/{id}/status", supplierId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new SupplierStatusActionRequest(SupplierStatus.ACTIVE, "Re-activate"))))
                .andExpect(status().isUnprocessableEntity());

        Supplier persisted = supplierRepository.findById(supplierId).orElseThrow();
        assertThat(persisted.getStatus()).isEqualTo(SupplierStatus.BLACKLISTED);
        assertThat(persisted.isComplianceVerified()).isTrue();
        assertThat(persisted.getRating()).isEqualByComparingTo("4.60");
    }

    @Test
    void rejectSupplierRequiresReasonAndPersistsStatus() throws Exception {
        long supplierId = registerSampleSupplier("SUP-IT-302", "33AABCU9603R1ZM");

        mockMvc.perform(post("/api/v1/suppliers/{id}/status", supplierId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new SupplierStatusActionRequest(SupplierStatus.REJECTED, ""))))
                .andExpect(status().isUnprocessableEntity());

        mockMvc.perform(post("/api/v1/suppliers/{id}/status", supplierId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new SupplierStatusActionRequest(SupplierStatus.REJECTED, "Incomplete tax filings"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.statusReason").value("Incomplete tax filings"));

        Supplier persisted = supplierRepository.findById(supplierId).orElseThrow();
        assertThat(persisted.getStatus()).isEqualTo(SupplierStatus.REJECTED);
        assertThat(persisted.getStatusReason()).isEqualTo("Incomplete tax filings");
    }

    private long registerSampleSupplier(String code, String taxId) throws Exception {
        SupplierRequest request = new SupplierRequest(
                code,
                "Vendor " + code,
                taxId,
                "Contact Person",
                code.toLowerCase() + "@example.com",
                "+91-80-11223344",
                "Industrial Estate",
                "India",
                "Pending docs"
        );
        MvcResult result = mockMvc.perform(post("/api/v1/suppliers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }
}
