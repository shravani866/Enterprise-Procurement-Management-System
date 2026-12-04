package com.vidzai.procurement.repository;

import com.vidzai.procurement.entity.SupplierComplianceDoc;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SupplierComplianceDocRepository extends JpaRepository<SupplierComplianceDoc, Long> {
    List<SupplierComplianceDoc> findBySupplierId(Long supplierId);
}
