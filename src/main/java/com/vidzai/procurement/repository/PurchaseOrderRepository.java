package com.vidzai.procurement.repository;

import com.vidzai.procurement.entity.PurchaseOrder;
import com.vidzai.procurement.entity.enums.POStatus;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PurchaseOrderRepository extends JpaRepository<PurchaseOrder, Long> {
    Optional<PurchaseOrder> findByPoNumber(String poNumber);
    Optional<PurchaseOrder> findByRequisitionId(Long requisitionId);
    boolean existsByRequisitionId(Long requisitionId);
    List<PurchaseOrder> findByStatus(POStatus status);
    List<PurchaseOrder> findAllByOrderByCreatedAtDesc();
    List<PurchaseOrder> findByStatusOrderByCreatedAtDesc(POStatus status);
    List<PurchaseOrder> findBySupplierIdOrderByCreatedAtDesc(Long supplierId);
    List<PurchaseOrder> findByDepartmentIdOrderByCreatedAtDesc(Long departmentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT po FROM PurchaseOrder po WHERE po.id = :id")
    Optional<PurchaseOrder> findByIdForUpdate(@Param("id") Long id);

    @Query("""
            SELECT po FROM PurchaseOrder po
            JOIN FETCH po.department d
            JOIN FETCH po.supplier s
            LEFT JOIN FETCH po.requisition r
            LEFT JOIN FETCH r.category c
            WHERE (:fromInstant IS NULL OR po.createdAt >= :fromInstant)
              AND (:toInstant IS NULL OR po.createdAt < :toInstant)
            ORDER BY po.createdAt ASC, po.id ASC
            """)
    List<PurchaseOrder> findAllForAnalytics(
            @Param("fromInstant") Instant fromInstant,
            @Param("toInstant") Instant toInstant
    );

    @Query("""
            SELECT i.purchaseOrder.id AS purchaseOrderId,
                   COALESCE(SUM(i.quantityOrdered), 0) AS totalOrderedQuantity,
                   COALESCE(SUM(i.quantityReceived), 0) AS totalReceivedQuantity,
                   COALESCE(SUM(i.unitPrice * i.quantityReceived), 0) AS totalReceivedValue
            FROM POItem i
            JOIN i.purchaseOrder po
            WHERE (:fromInstant IS NULL OR po.createdAt >= :fromInstant)
              AND (:toInstant IS NULL OR po.createdAt < :toInstant)
            GROUP BY i.purchaseOrder.id
            """)
    List<POItemAnalyticsProjection> aggregateItemsForAnalytics(
            @Param("fromInstant") Instant fromInstant,
            @Param("toInstant") Instant toInstant
    );

    interface POItemAnalyticsProjection {
        Long getPurchaseOrderId();
        Long getTotalOrderedQuantity();
        Long getTotalReceivedQuantity();
        BigDecimal getTotalReceivedValue();
    }
}
