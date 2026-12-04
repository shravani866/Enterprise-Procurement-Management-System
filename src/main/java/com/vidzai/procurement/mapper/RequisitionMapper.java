package com.vidzai.procurement.mapper;

import com.vidzai.procurement.dto.ApprovalStepResponse;
import com.vidzai.procurement.dto.RequisitionItemResponse;
import com.vidzai.procurement.dto.RequisitionResponse;
import com.vidzai.procurement.entity.ApprovalStep;
import com.vidzai.procurement.entity.PurchaseRequisition;
import com.vidzai.procurement.entity.RequisitionItem;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class RequisitionMapper {

    public RequisitionResponse toResponse(PurchaseRequisition requisition) {
        List<RequisitionItemResponse> itemResponses = requisition.getItems().stream()
                .map(this::toItemResponse)
                .toList();

        List<ApprovalStepResponse> stepResponses = requisition.getApprovalSteps().stream()
                .map(this::toApprovalStepResponse)
                .toList();

        return new RequisitionResponse(
                requisition.getId(),
                requisition.getRequisitionNumber(),
                requisition.getTitle(),
                requisition.getDescription(),
                requisition.getRequester().getUsername(),
                requisition.getRequester().getFullName(),
                requisition.getDepartment().getId(),
                requisition.getDepartment().getName(),
                requisition.getCategory().getId(),
                requisition.getCategory().getName(),
                requisition.getPreferredSupplier() != null ? requisition.getPreferredSupplier().getId() : null,
                requisition.getPreferredSupplier() != null ? requisition.getPreferredSupplier().getName() : null,
                requisition.getStatus(),
                requisition.getTotalAmount(),
                requisition.getCurrency(),
                requisition.getNeededByDate(),
                requisition.getSubmittedAt(),
                requisition.getApprovedAt(),
                requisition.getRejectionReason(),
                requisition.getVersion(),
                itemResponses,
                stepResponses,
                requisition.getCreatedAt(),
                requisition.getUpdatedAt()
        );
    }

    public RequisitionItemResponse toItemResponse(RequisitionItem item) {
        return new RequisitionItemResponse(
                item.getId(),
                item.getLineNumber(),
                item.getItemName(),
                item.getDescription(),
                item.getQuantity(),
                item.getUnitOfMeasure(),
                item.getUnitPrice(),
                item.getLineTotal(),
                item.getSuggestedSupplier() != null ? item.getSuggestedSupplier().getId() : null,
                item.getSuggestedSupplier() != null ? item.getSuggestedSupplier().getName() : null
        );
    }

    public ApprovalStepResponse toApprovalStepResponse(ApprovalStep step) {
        return new ApprovalStepResponse(
                step.getId(),
                step.getLevelOrder(),
                step.getRequiredRole(),
                step.getAssignedApprover() != null ? step.getAssignedApprover().getUsername() : null,
                step.getDelegatedFrom() != null ? step.getDelegatedFrom().getUsername() : null,
                step.getActedBy() != null ? step.getActedBy().getUsername() : null,
                step.getStatus(),
                step.getComments(),
                step.getDueAt(),
                step.getActedAt()
        );
    }
}
