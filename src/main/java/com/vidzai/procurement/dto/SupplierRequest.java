package com.vidzai.procurement.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record SupplierRequest(
        @NotBlank(message = "Supplier code is required")
        @Pattern(regexp = "^[A-Z0-9-]{3,40}$", message = "Supplier code must be 3-40 uppercase alphanumeric/hyphen characters")
        String supplierCode,

        @NotBlank(message = "Supplier name is required")
        @Size(max = 180)
        String name,

        @NotBlank(message = "GST / Tax ID is required")
        @Pattern(
                regexp = "^([0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]|TAX-[A-Z]{2}-[0-9A-Z]{4,12})$",
                message = "Tax ID must be a valid 15-char GSTIN (e.g. 29ABCDE1234F1Z5) or TAX-CC-XXXXXX format"
        )
        String taxId,

        @NotBlank(message = "Contact name is required")
        @Size(max = 120)
        String contactName,

        @NotBlank(message = "Contact email is required")
        @Email(message = "Contact email must be valid")
        @Size(max = 150)
        String contactEmail,

        @Size(max = 40)
        String contactPhone,

        @Size(max = 500)
        String address,

        @NotBlank(message = "Country is required")
        @Size(max = 80)
        String country,

        String complianceDocsSummary
) {
}
