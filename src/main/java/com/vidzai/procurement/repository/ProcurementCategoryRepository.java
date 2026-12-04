package com.vidzai.procurement.repository;

import com.vidzai.procurement.entity.ProcurementCategory;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProcurementCategoryRepository extends JpaRepository<ProcurementCategory, Long> {
    Optional<ProcurementCategory> findByCode(String code);
    boolean existsByCode(String code);
    boolean existsByName(String name);
    List<ProcurementCategory> findByActiveTrueOrderByNameAsc();
    List<ProcurementCategory> findAllByOrderByNameAsc();
}
