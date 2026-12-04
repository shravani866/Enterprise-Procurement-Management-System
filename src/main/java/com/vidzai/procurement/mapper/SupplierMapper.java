package com.vidzai.procurement.mapper;

import com.vidzai.procurement.dto.ComplianceDocResponse;
import com.vidzai.procurement.dto.SupplierRequest;
import com.vidzai.procurement.dto.SupplierResponse;
import com.vidzai.procurement.entity.Supplier;
import com.vidzai.procurement.entity.SupplierComplianceDoc;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class SupplierMapper {

    public SupplierResponse toResponse(Supplier supplier) {
        List<ComplianceDocResponse> docs = supplier.getComplianceDocs().stream()
                .map(this::toComplianceDocResponse)
                .toList();

        return new SupplierResponse(
                supplier.getId(),
                supplier.getSupplierCode(),
                supplier.getName(),
                supplier.getTaxId(),
                supplier.getContactName(),
                supplier.getContactEmail(),
                supplier.getContactPhone(),
                supplier.getAddress(),
                supplier.getCountry(),
                supplier.getStatus(),
                supplier.getStatusReason(),
                supplier.getRating(),
                supplier.getOnTimeDeliveryRate(),
                supplier.isComplianceVerified(),
                supplier.getComplianceDocsSummary(),
                docs,
                supplier.getCreatedAt(),
                supplier.getUpdatedAt()
        );
    }

    public ComplianceDocResponse toComplianceDocResponse(SupplierComplianceDoc doc) {
        return new ComplianceDocResponse(
                doc.getId(),
                doc.getDocType(),
                doc.getDocNumber(),
                doc.getDocumentUrl(),
                doc.getIssuedAt(),
                doc.getExpiresAt(),
                doc.isVerified(),
                doc.getVerifiedBy() != null ? doc.getVerifiedBy().getUsername() : null,
                doc.getNotes(),
                doc.getCreatedAt()
        );
    }

    public void updateEntityFromRequest(Supplier supplier, SupplierRequest request) {
        supplier.setSupplierCode(request.supplierCode().trim().toUpperCase());
        supplier.setName(request.name().trim());
        supplier.setTaxId(request.taxId().trim().toUpperCase());
        supplier.setContactName(request.contactName().trim());
        supplier.setContactEmail(request.contactEmail().trim().toLowerCase());
        supplier.setContactPhone(request.contactPhone());
        supplier.setAddress(request.address());
        supplier.setCountry(request.country().trim());
        supplier.setComplianceDocsSummary(request.complianceDocsSummary());
    }
}
