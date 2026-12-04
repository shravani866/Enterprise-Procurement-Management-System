package com.vidzai.procurement.repository;

import com.vidzai.procurement.entity.ApprovalRule;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ApprovalRuleRepository extends JpaRepository<ApprovalRule, Long> {
    List<ApprovalRule> findByActiveTrueOrderByLevelOrderAscIdAsc();
    List<ApprovalRule> findAllByOrderByLevelOrderAscIdAsc();
}
