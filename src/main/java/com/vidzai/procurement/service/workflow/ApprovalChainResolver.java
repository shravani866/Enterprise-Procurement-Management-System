package com.vidzai.procurement.service.workflow;

import com.vidzai.procurement.entity.ApprovalRule;
import com.vidzai.procurement.entity.PurchaseRequisition;
import com.vidzai.procurement.exception.BusinessRuleException;
import com.vidzai.procurement.repository.ApprovalRuleRepository;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Resolves the ordered multi-level {@link ApprovalRule} chain for a
 * {@link PurchaseRequisition} based on department, category, and total amount.
 */
@Component
public class ApprovalChainResolver {

    private final ApprovalRuleRepository approvalRuleRepository;

    public ApprovalChainResolver(ApprovalRuleRepository approvalRuleRepository) {
        this.approvalRuleRepository = approvalRuleRepository;
    }

    /**
     * Resolves an ordered list of approval rules (one per {@code levelOrder})
     * matching the requisition's department, category, and amount.
     *
     * @param requisition purchase requisition to route
     * @return ordered list of resolved {@link ApprovalRule}s
     */
    public List<ApprovalRule> resolveChain(PurchaseRequisition requisition) {
        Long deptId = requisition.getDepartment().getId();
        Long categoryId = requisition.getCategory().getId();
        BigDecimal amount = requisition.getTotalAmount();

        List<ApprovalRule> matching = approvalRuleRepository.findByActiveTrueOrderByLevelOrderAscIdAsc()
                .stream()
                .filter(rule -> matchesScope(rule, deptId, categoryId, amount))
                .toList();

        if (matching.isEmpty()) {
            throw new BusinessRuleException(
                    "No active approval rules found for department " + requisition.getDepartment().getCode()
                            + ", category " + requisition.getCategory().getCode()
                            + ", amount " + amount);
        }

        Map<Integer, List<ApprovalRule>> byLevel = matching.stream()
                .collect(Collectors.groupingBy(ApprovalRule::getLevelOrder, TreeMap::new, Collectors.toList()));

        List<ApprovalRule> resolved = new ArrayList<>();
        for (Map.Entry<Integer, List<ApprovalRule>> entry : byLevel.entrySet()) {
            resolved.add(selectRuleForLevel(entry.getKey(), entry.getValue()));
        }
        return resolved;
    }

    private boolean matchesScope(ApprovalRule rule, Long deptId, Long categoryId, BigDecimal amount) {
        boolean deptMatches = rule.getDepartment() == null || rule.getDepartment().getId().equals(deptId);
        boolean catMatches = rule.getCategory() == null || rule.getCategory().getId().equals(categoryId);
        boolean minMatches = amount.compareTo(rule.getMinAmount()) >= 0;
        boolean maxMatches = rule.getMaxAmount() == null || amount.compareTo(rule.getMaxAmount()) <= 0;
        return deptMatches && catMatches && minMatches && maxMatches;
    }

    private ApprovalRule selectRuleForLevel(int levelOrder, List<ApprovalRule> candidates) {
        if (candidates.size() == 1) {
            return candidates.get(0);
        }

        int maxScore = candidates.stream()
                .mapToInt(this::specificityScore)
                .max()
                .orElse(0);

        List<ApprovalRule> topCandidates = candidates.stream()
                .filter(rule -> specificityScore(rule) == maxScore)
                .toList();

        if (topCandidates.size() > 1) {
            String ruleNames = topCandidates.stream()
                    .map(ApprovalRule::getName)
                    .collect(Collectors.joining(", "));
            throw new BusinessRuleException(
                    "Conflicting active approval rules at level " + levelOrder + ": " + ruleNames);
        }
        return topCandidates.get(0);
    }

    private int specificityScore(ApprovalRule rule) {
        int score = 0;
        if (rule.getDepartment() != null) {
            score += 2;
        }
        if (rule.getCategory() != null) {
            score += 1;
        }
        return score;
    }
}
