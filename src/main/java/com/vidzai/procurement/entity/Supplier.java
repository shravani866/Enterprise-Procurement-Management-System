package com.vidzai.procurement.entity;

import com.vidzai.procurement.entity.enums.SupplierStatus;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "suppliers")
public class Supplier extends BaseTimestampedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "supplier_code", nullable = false, unique = true, length = 40)
    private String supplierCode;

    @Column(name = "name", nullable = false, length = 180)
    private String name;

    @Column(name = "tax_id", nullable = false, unique = true, length = 60)
    private String taxId;

    @Column(name = "contact_name", nullable = false, length = 120)
    private String contactName;

    @Column(name = "contact_email", nullable = false, length = 150)
    private String contactEmail;

    @Column(name = "contact_phone", length = 40)
    private String contactPhone;

    @Column(name = "address", length = 500)
    private String address;

    @Column(name = "country", nullable = false, length = 80)
    private String country = "USA";

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private SupplierStatus status = SupplierStatus.PENDING_VALIDATION;

    @Column(name = "rating", nullable = false, precision = 3, scale = 2)
    private BigDecimal rating = BigDecimal.ZERO;

    @Column(name = "on_time_delivery_rate", nullable = false, precision = 5, scale = 2)
    private BigDecimal onTimeDeliveryRate = new BigDecimal("100.00");

    @Column(name = "compliance_verified", nullable = false)
    private boolean complianceVerified = false;

    @Column(name = "compliance_docs_summary", columnDefinition = "TEXT")
    private String complianceDocsSummary;

    @Column(name = "status_reason", length = 500)
    private String statusReason;

    @OneToMany(mappedBy = "supplier", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<SupplierComplianceDoc> complianceDocs = new ArrayList<>();

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getSupplierCode() {
        return supplierCode;
    }

    public void setSupplierCode(String supplierCode) {
        this.supplierCode = supplierCode;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getTaxId() {
        return taxId;
    }

    public void setTaxId(String taxId) {
        this.taxId = taxId;
    }

    public String getContactName() {
        return contactName;
    }

    public void setContactName(String contactName) {
        this.contactName = contactName;
    }

    public String getContactEmail() {
        return contactEmail;
    }

    public void setContactEmail(String contactEmail) {
        this.contactEmail = contactEmail;
    }

    public String getContactPhone() {
        return contactPhone;
    }

    public void setContactPhone(String contactPhone) {
        this.contactPhone = contactPhone;
    }

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        this.address = address;
    }

    public String getCountry() {
        return country;
    }

    public void setCountry(String country) {
        this.country = country;
    }

    public SupplierStatus getStatus() {
        return status;
    }

    public void setStatus(SupplierStatus status) {
        this.status = status;
    }

    public BigDecimal getRating() {
        return rating;
    }

    public void setRating(BigDecimal rating) {
        this.rating = rating;
    }

    public BigDecimal getOnTimeDeliveryRate() {
        return onTimeDeliveryRate;
    }

    public void setOnTimeDeliveryRate(BigDecimal onTimeDeliveryRate) {
        this.onTimeDeliveryRate = onTimeDeliveryRate;
    }

    public boolean isComplianceVerified() {
        return complianceVerified;
    }

    public void setComplianceVerified(boolean complianceVerified) {
        this.complianceVerified = complianceVerified;
    }

    public String getComplianceDocsSummary() {
        return complianceDocsSummary;
    }

    public void setComplianceDocsSummary(String complianceDocsSummary) {
        this.complianceDocsSummary = complianceDocsSummary;
    }

    public String getStatusReason() {
        return statusReason;
    }

    public void setStatusReason(String statusReason) {
        this.statusReason = statusReason;
    }

    public List<SupplierComplianceDoc> getComplianceDocs() {
        return complianceDocs;
    }

    public void setComplianceDocs(List<SupplierComplianceDoc> complianceDocs) {
        this.complianceDocs = complianceDocs;
    }
}
