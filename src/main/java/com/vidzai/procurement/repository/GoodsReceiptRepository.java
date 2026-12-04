package com.vidzai.procurement.repository;

import com.vidzai.procurement.entity.GoodsReceipt;
import com.vidzai.procurement.entity.enums.GoodsReceiptStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GoodsReceiptRepository extends JpaRepository<GoodsReceipt, Long> {
    Optional<GoodsReceipt> findByReceiptNumber(String receiptNumber);
    List<GoodsReceipt> findByPurchaseOrderId(Long purchaseOrderId);
    List<GoodsReceipt> findAllByOrderByReceivedAtDescIdDesc();
    List<GoodsReceipt> findByStatusOrderByReceivedAtDescIdDesc(GoodsReceiptStatus status);
    List<GoodsReceipt> findByPurchaseOrderIdOrderByReceivedAtDescIdDesc(Long purchaseOrderId);
    List<GoodsReceipt> findByPurchaseOrderIdOrderByReceivedAtAscIdAsc(Long purchaseOrderId);

    @Query("""
            SELECT gr FROM GoodsReceipt gr
            JOIN FETCH gr.purchaseOrder po
            JOIN FETCH po.supplier s
            WHERE (:fromInstant IS NULL OR gr.receivedAt >= :fromInstant)
              AND (:toInstant IS NULL OR gr.receivedAt < :toInstant)
            ORDER BY gr.receivedAt ASC, gr.id ASC
            """)
    List<GoodsReceipt> findAllForAnalytics(
            @Param("fromInstant") Instant fromInstant,
            @Param("toInstant") Instant toInstant
    );

    @Query("""
            SELECT gri.goodsReceipt.id AS goodsReceiptId,
                   COALESCE(SUM(gri.quantityReceived), 0) AS totalReceivedQuantity,
                   COALESCE(SUM(gri.quantityAccepted), 0) AS totalAcceptedQuantity,
                   COALESCE(SUM(gri.quantityRejected), 0) AS totalRejectedQuantity,
                   COALESCE(SUM(poi.unitPrice * gri.quantityReceived), 0) AS totalReceivedValue
            FROM GoodsReceiptItem gri
            JOIN gri.goodsReceipt gr
            JOIN gri.poItem poi
            WHERE (:fromInstant IS NULL OR gr.receivedAt >= :fromInstant)
              AND (:toInstant IS NULL OR gr.receivedAt < :toInstant)
            GROUP BY gri.goodsReceipt.id
            """)
    List<GoodsReceiptItemAnalyticsProjection> aggregateItemsForAnalytics(
            @Param("fromInstant") Instant fromInstant,
            @Param("toInstant") Instant toInstant
    );

    interface GoodsReceiptItemAnalyticsProjection {
        Long getGoodsReceiptId();
        Long getTotalReceivedQuantity();
        Long getTotalAcceptedQuantity();
        Long getTotalRejectedQuantity();
        BigDecimal getTotalReceivedValue();
    }
}
