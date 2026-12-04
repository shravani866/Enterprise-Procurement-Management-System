package com.vidzai.procurement.repository;

import com.vidzai.procurement.entity.PurchaseRequisition;
import com.vidzai.procurement.entity.enums.RequisitionStatus;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PurchaseRequisitionRepository extends JpaRepository<PurchaseRequisition, Long> {
    Optional<PurchaseRequisition> findByRequisitionNumber(String requisitionNumber);
    List<PurchaseRequisition> findByStatus(RequisitionStatus status);
    List<PurchaseRequisition> findByRequesterId(Long requesterId);
    List<PurchaseRequisition> findByRequester_UsernameOrderByCreatedAtDesc(String username);
    List<PurchaseRequisition> findAllByOrderByCreatedAtDesc();

    @Query("""
            SELECT COALESCE(SUM(r.totalAmount), 0)
            FROM PurchaseRequisition r
            WHERE r.department.id = :departmentId
              AND r.status NOT IN ('DRAFT', 'REJECTED', 'CANCELLED', 'RETURNED_FOR_CHANGES')
              AND (:excludeId IS NULL OR r.id <> :excludeId)
            """)
    BigDecimal sumCommittedSpendByDepartment(
            @Param("departmentId") Long departmentId,
            @Param("excludeId") Long excludeId
    );
}
