package com.vidzai.procurement.repository;

import com.vidzai.procurement.entity.ApprovalStep;
import com.vidzai.procurement.entity.enums.ApprovalStepStatus;
import com.vidzai.procurement.entity.enums.RoleName;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ApprovalStepRepository extends JpaRepository<ApprovalStep, Long> {
    List<ApprovalStep> findByRequisitionIdOrderByLevelOrderAsc(Long requisitionId);
    List<ApprovalStep> findByStatus(ApprovalStepStatus status);
    List<ApprovalStep> findByStatusInAndDueAtBefore(Collection<ApprovalStepStatus> statuses, Instant cutoff);

    @Query("""
            SELECT s FROM ApprovalStep s
            JOIN FETCH s.requisition r
            WHERE s.status IN :activeStatuses
              AND (
                  s.assignedApprover.id = :userId
                  OR (s.assignedApprover IS NULL AND s.requiredRole IN :roles)
              )
              AND NOT EXISTS (
                  SELECT prev FROM ApprovalStep prev
                  WHERE prev.requisition.id = r.id
                    AND prev.levelOrder < s.levelOrder
                    AND prev.status IN :activeStatuses
              )
            ORDER BY s.dueAt ASC NULLS LAST, s.createdAt ASC
            """)
    List<ApprovalStep> findInboxSteps(
            @Param("userId") Long userId,
            @Param("roles") Collection<RoleName> roles,
            @Param("activeStatuses") Collection<ApprovalStepStatus> activeStatuses
    );
}
