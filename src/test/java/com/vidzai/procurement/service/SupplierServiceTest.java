package com.vidzai.procurement.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.vidzai.procurement.dto.ComplianceDocRequest;
import com.vidzai.procurement.dto.SupplierRatingRequest;
import com.vidzai.procurement.dto.SupplierRequest;
import com.vidzai.procurement.dto.SupplierResponse;
import com.vidzai.procurement.dto.SupplierStatusActionRequest;
import com.vidzai.procurement.entity.Supplier;
import com.vidzai.procurement.entity.SupplierComplianceDoc;
import com.vidzai.procurement.entity.User;
import com.vidzai.procurement.entity.enums.AuditAction;
import com.vidzai.procurement.entity.enums.SupplierStatus;
import com.vidzai.procurement.exception.BusinessRuleException;
import com.vidzai.procurement.exception.ResourceNotFoundException;
import com.vidzai.procurement.mapper.SupplierMapper;
import com.vidzai.procurement.repository.SupplierComplianceDocRepository;
import com.vidzai.procurement.repository.SupplierRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SupplierServiceTest {

    @Mock
    private SupplierRepository supplierRepository;
    @Mock
    private SupplierComplianceDocRepository complianceDocRepository;
    @Mock
    private AuditLogService auditLogService;
    @Mock
    private CurrentUserService currentUserService;

    private SupplierService supplierService;
    private User actor;

    @BeforeEach
    void setUp() {
        supplierService = new SupplierService(
                supplierRepository,
                complianceDocRepository,
                new SupplierMapper(),
                auditLogService,
                currentUserService
        );
        actor = new User();
        actor.setId(5L);
        actor.setUsername("supplier.mgr");
    }

    @Test
    void registerSupplierCreatesPendingSupplierAndAuditLog() {
        SupplierRequest request = validSupplierRequest("sup-2001", "29ABCDE1234F1Z5");
        when(supplierRepository.existsBySupplierCode("SUP-2001")).thenReturn(false);
        when(supplierRepository.existsByTaxId("29ABCDE1234F1Z5")).thenReturn(false);
        when(supplierRepository.save(any(Supplier.class))).thenAnswer(inv -> {
            Supplier s = inv.getArgument(0);
            s.setId(10L);
            return s;
        });
        when(currentUserService.resolveActor("supplier.mgr", "supplier.mgr")).thenReturn(actor);

        SupplierResponse response = supplierService.registerSupplier(request, "supplier.mgr");

        assertThat(response.id()).isEqualTo(10L);
        assertThat(response.supplierCode()).isEqualTo("SUP-2001");
        assertThat(response.taxId()).isEqualTo("29ABCDE1234F1Z5");
        assertThat(response.status()).isEqualTo(SupplierStatus.PENDING_VALIDATION);
        assertThat(response.complianceVerified()).isFalse();
        verify(auditLogService).record(eq("SUPPLIER"), eq(10L), eq(AuditAction.CREATE), eq(actor), any());
    }

    @Test
    void registerSupplierRejectsDuplicateCodeOrTaxId() {
        SupplierRequest request = validSupplierRequest("SUP-1001", "29ABCDE1234F1Z5");
        when(supplierRepository.existsBySupplierCode("SUP-1001")).thenReturn(true);

        assertThatThrownBy(() -> supplierService.registerSupplier(request, "supplier.mgr"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Supplier code already exists");

        when(supplierRepository.existsBySupplierCode("SUP-1001")).thenReturn(false);
        when(supplierRepository.existsByTaxId("29ABCDE1234F1Z5")).thenReturn(true);

        assertThatThrownBy(() -> supplierService.registerSupplier(request, "supplier.mgr"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Tax ID / GSTIN already exists");
    }

    @Test
    void verifyComplianceDocumentMarksSupplierCompliant() {
        Supplier supplier = buildSupplier(11L, SupplierStatus.PENDING_VALIDATION, false);
        SupplierComplianceDoc doc = new SupplierComplianceDoc();
        doc.setId(100L);
        doc.setSupplier(supplier);
        doc.setDocType("GST_CERT");
        doc.setDocNumber("GST-29-001");
        doc.setVerified(false);
        supplier.getComplianceDocs().add(doc);

        when(supplierRepository.findById(11L)).thenReturn(Optional.of(supplier));
        when(complianceDocRepository.findById(100L)).thenReturn(Optional.of(doc));
        when(currentUserService.resolveActor(null, "supplier.mgr")).thenReturn(actor);
        when(supplierRepository.save(any(Supplier.class))).thenAnswer(inv -> inv.getArgument(0));

        SupplierResponse response = supplierService.verifyComplianceDocument(11L, 100L, null);

        assertThat(response.complianceVerified()).isTrue();
        assertThat(response.complianceDocs()).hasSize(1);
        assertThat(response.complianceDocs().get(0).verified()).isTrue();
        assertThat(response.complianceDocs().get(0).verifiedByUsername()).isEqualTo("supplier.mgr");
    }

    @Test
    void addComplianceDocumentWithVerifiedFlagMarksSupplierCompliant() {
        Supplier supplier = buildSupplier(12L, SupplierStatus.PENDING_VALIDATION, false);
        when(supplierRepository.findById(12L)).thenReturn(Optional.of(supplier));
        when(currentUserService.resolveActor("supplier.mgr", "supplier.mgr")).thenReturn(actor);
        when(complianceDocRepository.save(any(SupplierComplianceDoc.class))).thenAnswer(inv -> {
            SupplierComplianceDoc savedDoc = inv.getArgument(0);
            savedDoc.setId(201L);
            return savedDoc;
        });
        when(supplierRepository.save(any(Supplier.class))).thenAnswer(inv -> inv.getArgument(0));

        ComplianceDocRequest docRequest = new ComplianceDocRequest(
                "ISO_27001",
                "ISO-2026-99",
                "https://docs.example.com/iso.pdf",
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2028, 1, 1),
                true,
                "Verified certificate"
        );

        SupplierResponse response = supplierService.addComplianceDocument(12L, docRequest, "supplier.mgr");

        assertThat(response.complianceVerified()).isTrue();
        assertThat(response.complianceDocs()).hasSize(1);
    }

    @Test
    void activateSupplierRequiresVerifiedCompliance() {
        Supplier unverified = buildSupplier(13L, SupplierStatus.PENDING_VALIDATION, false);
        when(supplierRepository.findById(13L)).thenReturn(Optional.of(unverified));

        assertThatThrownBy(() -> supplierService.changeStatus(
                13L,
                new SupplierStatusActionRequest(SupplierStatus.ACTIVE, "Approve"),
                "supplier.mgr"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("compliance document is verified");
    }

    @Test
    void activateSuspendAndBlacklistLifecycleTransitions() {
        Supplier supplier = buildSupplier(14L, SupplierStatus.PENDING_VALIDATION, true);
        when(supplierRepository.findById(14L)).thenReturn(Optional.of(supplier));
        when(supplierRepository.save(any(Supplier.class))).thenAnswer(inv -> inv.getArgument(0));
        when(currentUserService.resolveActor("supplier.mgr", "supplier.mgr")).thenReturn(actor);

        SupplierResponse activated = supplierService.changeStatus(
                14L, new SupplierStatusActionRequest(SupplierStatus.ACTIVE, "Compliance passed"), "supplier.mgr");
        assertThat(activated.status()).isEqualTo(SupplierStatus.ACTIVE);

        SupplierResponse suspended = supplierService.changeStatus(
                14L, new SupplierStatusActionRequest(SupplierStatus.SUSPENDED, "Late deliveries"), "supplier.mgr");
        assertThat(suspended.status()).isEqualTo(SupplierStatus.SUSPENDED);

        SupplierResponse blacklisted = supplierService.changeStatus(
                14L, new SupplierStatusActionRequest(SupplierStatus.BLACKLISTED, "Compliance breach"), "supplier.mgr");
        assertThat(blacklisted.status()).isEqualTo(SupplierStatus.BLACKLISTED);

        assertThatThrownBy(() -> supplierService.changeStatus(
                14L, new SupplierStatusActionRequest(SupplierStatus.ACTIVE, "Re-enable"), "supplier.mgr"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Cannot transition supplier from BLACKLISTED");
    }

    @Test
    void rejectAndBlacklistRequireReason() {
        Supplier supplier = buildSupplier(15L, SupplierStatus.PENDING_VALIDATION, false);
        when(supplierRepository.findById(15L)).thenReturn(Optional.of(supplier));

        assertThatThrownBy(() -> supplierService.changeStatus(
                15L, new SupplierStatusActionRequest(SupplierStatus.REJECTED, "  "), "supplier.mgr"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("reason is required");

        when(supplierRepository.save(any(Supplier.class))).thenAnswer(inv -> inv.getArgument(0));
        when(currentUserService.resolveActor("supplier.mgr", "supplier.mgr")).thenReturn(actor);

        SupplierResponse rejected = supplierService.changeStatus(
                15L, new SupplierStatusActionRequest(SupplierStatus.REJECTED, "Invalid GST certificate"), "supplier.mgr");
        assertThat(rejected.status()).isEqualTo(SupplierStatus.REJECTED);
        assertThat(rejected.statusReason()).isEqualTo("Invalid GST certificate");
    }

    @Test
    void updatePerformanceRatingAndMissingSupplierHandling() {
        Supplier supplier = buildSupplier(16L, SupplierStatus.ACTIVE, true);
        when(supplierRepository.findById(16L)).thenReturn(Optional.of(supplier));
        when(supplierRepository.save(any(Supplier.class))).thenAnswer(inv -> inv.getArgument(0));
        when(currentUserService.resolveActor("supplier.mgr", "supplier.mgr")).thenReturn(actor);

        SupplierResponse updated = supplierService.updatePerformanceRating(
                16L,
                new SupplierRatingRequest(new BigDecimal("4.80"), new BigDecimal("97.50")),
                "supplier.mgr"
        );
        assertThat(updated.rating()).isEqualByComparingTo("4.80");
        assertThat(updated.onTimeDeliveryRate()).isEqualByComparingTo("97.50");

        when(supplierRepository.findById(999L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> supplierService.getSupplier(999L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private SupplierRequest validSupplierRequest(String code, String taxId) {
        return new SupplierRequest(
                code,
                "Delta Industrial Supplies",
                taxId,
                "Meera Iyer",
                "meera@delta.example.com",
                "+91-80-22334455",
                "100 MG Road, Bengaluru",
                "India",
                "GSTIN uploaded"
        );
    }

    private Supplier buildSupplier(Long id, SupplierStatus status, boolean complianceVerified) {
        Supplier supplier = new Supplier();
        supplier.setId(id);
        supplier.setSupplierCode("SUP-" + id);
        supplier.setName("Supplier " + id);
        supplier.setTaxId("TAX-IN-1000" + id);
        supplier.setContactName("Contact " + id);
        supplier.setContactEmail("contact" + id + "@example.com");
        supplier.setCountry("India");
        supplier.setStatus(status);
        supplier.setComplianceVerified(complianceVerified);
        supplier.setRating(BigDecimal.ZERO);
        supplier.setOnTimeDeliveryRate(new BigDecimal("100.00"));
        return supplier;
    }
}
