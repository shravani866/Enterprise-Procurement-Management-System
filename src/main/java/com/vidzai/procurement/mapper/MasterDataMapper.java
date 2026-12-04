package com.vidzai.procurement.mapper;

import com.vidzai.procurement.dto.ApprovalRuleResponse;
import com.vidzai.procurement.dto.CategoryResponse;
import com.vidzai.procurement.dto.DepartmentResponse;
import com.vidzai.procurement.entity.ApprovalRule;
import com.vidzai.procurement.entity.Department;
import com.vidzai.procurement.entity.ProcurementCategory;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;

@Component
public class MasterDataMapper {

    public DepartmentResponse toDepartmentResponse(Department department, BigDecimal committedSpend) {
        BigDecimal committed = committedSpend != null ? committedSpend : BigDecimal.ZERO;
        BigDecimal remaining = department.getAnnualBudget().subtract(committed);
        return new DepartmentResponse(
                department.getId(),
                department.getCode(),
                department.getName(),
                department.getCostCenter(),
                department.getAnnualBudget(),
                committed,
                remaining,
                department.isActive(),
                department.getCreatedAt()
        );
    }

    public CategoryResponse toCategoryResponse(ProcurementCategory category) {
        return new CategoryResponse(
                category.getId(),
                category.getCode(),
                category.getName(),
                category.getDescription(),
                category.getParentCategory() != null ? category.getParentCategory().getId() : null,
                category.getParentCategory() != null ? category.getParentCategory().getName() : null,
                category.isActive(),
                category.getCreatedAt()
        );
    }

    public ApprovalRuleResponse toApprovalRuleResponse(ApprovalRule rule) {
        return new ApprovalRuleResponse(
                rule.getId(),
                rule.getName(),
                rule.getDepartment() != null ? rule.getDepartment().getId() : null,
                rule.getDepartment() != null ? rule.getDepartment().getName() : "All Departments",
                rule.getCategory() != null ? rule.getCategory().getId() : null,
                rule.getCategory() != null ? rule.getCategory().getName() : "All Categories",
                rule.getMinAmount(),
                rule.getMaxAmount(),
                rule.getLevelOrder(),
                rule.getApproverRole(),
                rule.getEscalationRole(),
                rule.getSlaHours(),
                rule.isActive(),
                rule.getCreatedAt()
        );
    }
}
