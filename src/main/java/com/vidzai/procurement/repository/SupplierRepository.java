package com.vidzai.procurement.repository;

import com.vidzai.procurement.entity.Supplier;
import com.vidzai.procurement.entity.enums.SupplierStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SupplierRepository extends JpaRepository<Supplier, Long> {
    Optional<Supplier> findBySupplierCode(String supplierCode);
    Optional<Supplier> findByTaxId(String taxId);
    boolean existsBySupplierCode(String supplierCode);
    boolean existsByTaxId(String taxId);
    List<Supplier> findByStatus(SupplierStatus status);
    List<Supplier> findByStatusOrderByNameAsc(SupplierStatus status);
    List<Supplier> findAllByOrderByNameAsc();
}
