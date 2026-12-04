package com.vidzai.procurement.service.workflow;

import com.vidzai.procurement.entity.ApprovalStep;
import com.vidzai.procurement.entity.PurchaseRequisition;
import com.vidzai.procurement.entity.enums.ApprovalStepStatus;
import com.vidzai.procurement.entity.enums.RequisitionStatus;
import com.vidzai.procurement.exception.BusinessRuleException;
import java.util.EnumMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Centralized state machine governing valid status transitions for
 * {@link PurchaseRequisition} and {@link ApprovalStep} entities.
 */
@Component
public class RequisitionStateMachine {

    public enum RequisitionTrigger {
        SUBMIT,
        ROUTE_TO_APPROVAL,
        ADVANCE_LEVEL,
        COMPLETE_APPROVAL,
        REJECT,
        RETURN_FOR_CHANGES,
        ESCALATE,
        REASSIGN,
        CANCEL,
        CONVERT_TO_PO
    }

    public enum ApprovalStepTrigger {
        APPROVE,
        REJECT,
        RETURN,
        ESCALATE,
        TIMEOUT,
        REASSIGN,
        SKIP
    }

    private static final Map<RequisitionStatus, Map<RequisitionTrigger, RequisitionStatus>> REQUISITION_TRANSITIONS =
            buildRequisitionTransitions();

    private static final Map<ApprovalStepStatus, Map<ApprovalStepTrigger, ApprovalStepStatus>> STEP_TRANSITIONS =
            buildStepTransitions();

    private static Map<RequisitionStatus, Map<RequisitionTrigger, RequisitionStatus>> buildRequisitionTransitions() {
        EnumMap<RequisitionStatus, Map<RequisitionTrigger, RequisitionStatus>> map =
                new EnumMap<>(RequisitionStatus.class);

        map.put(RequisitionStatus.DRAFT, Map.of(
                RequisitionTrigger.SUBMIT, RequisitionStatus.SUBMITTED,
                RequisitionTrigger.CANCEL, RequisitionStatus.CANCELLED
        ));
        map.put(RequisitionStatus.RETURNED_FOR_CHANGES, Map.of(
                RequisitionTrigger.SUBMIT, RequisitionStatus.SUBMITTED,
                RequisitionTrigger.CANCEL, RequisitionStatus.CANCELLED
        ));
        map.put(RequisitionStatus.SUBMITTED, Map.of(
                RequisitionTrigger.ROUTE_TO_APPROVAL, RequisitionStatus.PENDING_APPROVAL,
                RequisitionTrigger.CANCEL, RequisitionStatus.CANCELLED
        ));
        map.put(RequisitionStatus.PENDING_APPROVAL, Map.of(
                RequisitionTrigger.ADVANCE_LEVEL, RequisitionStatus.PENDING_APPROVAL,
                RequisitionTrigger.COMPLETE_APPROVAL, RequisitionStatus.APPROVED,
                RequisitionTrigger.REJECT, RequisitionStatus.REJECTED,
                RequisitionTrigger.RETURN_FOR_CHANGES, RequisitionStatus.RETURNED_FOR_CHANGES,
                RequisitionTrigger.ESCALATE, RequisitionStatus.ESCALATED,
                RequisitionTrigger.REASSIGN, RequisitionStatus.PENDING_APPROVAL,
                RequisitionTrigger.CANCEL, RequisitionStatus.CANCELLED
        ));
        map.put(RequisitionStatus.ESCALATED, Map.of(
                RequisitionTrigger.ADVANCE_LEVEL, RequisitionStatus.PENDING_APPROVAL,
                RequisitionTrigger.COMPLETE_APPROVAL, RequisitionStatus.APPROVED,
                RequisitionTrigger.REJECT, RequisitionStatus.REJECTED,
                RequisitionTrigger.RETURN_FOR_CHANGES, RequisitionStatus.RETURNED_FOR_CHANGES,
                RequisitionTrigger.ESCALATE, RequisitionStatus.ESCALATED,
                RequisitionTrigger.REASSIGN, RequisitionStatus.PENDING_APPROVAL,
                RequisitionTrigger.CANCEL, RequisitionStatus.CANCELLED
        ));
        map.put(RequisitionStatus.APPROVED, Map.of(
                RequisitionTrigger.CONVERT_TO_PO, RequisitionStatus.CONVERTED_TO_PO
        ));
        map.put(RequisitionStatus.REJECTED, Map.of());
        map.put(RequisitionStatus.CANCELLED, Map.of());
        map.put(RequisitionStatus.CONVERTED_TO_PO, Map.of());

        return Map.copyOf(map);
    }

    private static Map<ApprovalStepStatus, Map<ApprovalStepTrigger, ApprovalStepStatus>> buildStepTransitions() {
        EnumMap<ApprovalStepStatus, Map<ApprovalStepTrigger, ApprovalStepStatus>> map =
                new EnumMap<>(ApprovalStepStatus.class);

        map.put(ApprovalStepStatus.PENDING, Map.of(
                ApprovalStepTrigger.APPROVE, ApprovalStepStatus.APPROVED,
                ApprovalStepTrigger.REJECT, ApprovalStepStatus.REJECTED,
                ApprovalStepTrigger.RETURN, ApprovalStepStatus.RETURNED,
                ApprovalStepTrigger.ESCALATE, ApprovalStepStatus.ESCALATED,
                ApprovalStepTrigger.TIMEOUT, ApprovalStepStatus.TIMED_OUT,
                ApprovalStepTrigger.REASSIGN, ApprovalStepStatus.REASSIGNED,
                ApprovalStepTrigger.SKIP, ApprovalStepStatus.SKIPPED
        ));
        map.put(ApprovalStepStatus.REASSIGNED, Map.of(
                ApprovalStepTrigger.APPROVE, ApprovalStepStatus.APPROVED,
                ApprovalStepTrigger.REJECT, ApprovalStepStatus.REJECTED,
                ApprovalStepTrigger.RETURN, ApprovalStepStatus.RETURNED,
                ApprovalStepTrigger.ESCALATE, ApprovalStepStatus.ESCALATED,
                ApprovalStepTrigger.TIMEOUT, ApprovalStepStatus.TIMED_OUT,
                ApprovalStepTrigger.REASSIGN, ApprovalStepStatus.REASSIGNED,
                ApprovalStepTrigger.SKIP, ApprovalStepStatus.SKIPPED
        ));
        map.put(ApprovalStepStatus.ESCALATED, Map.of(
                ApprovalStepTrigger.APPROVE, ApprovalStepStatus.APPROVED,
                ApprovalStepTrigger.REJECT, ApprovalStepStatus.REJECTED,
                ApprovalStepTrigger.RETURN, ApprovalStepStatus.RETURNED,
                ApprovalStepTrigger.REASSIGN, ApprovalStepStatus.REASSIGNED,
                ApprovalStepTrigger.SKIP, ApprovalStepStatus.SKIPPED
        ));
        map.put(ApprovalStepStatus.TIMED_OUT, Map.of(
                ApprovalStepTrigger.APPROVE, ApprovalStepStatus.APPROVED,
                ApprovalStepTrigger.REJECT, ApprovalStepStatus.REJECTED,
                ApprovalStepTrigger.RETURN, ApprovalStepStatus.RETURNED,
                ApprovalStepTrigger.REASSIGN, ApprovalStepStatus.REASSIGNED,
                ApprovalStepTrigger.SKIP, ApprovalStepStatus.SKIPPED
        ));
        map.put(ApprovalStepStatus.APPROVED, Map.of());
        map.put(ApprovalStepStatus.REJECTED, Map.of());
        map.put(ApprovalStepStatus.RETURNED, Map.of());
        map.put(ApprovalStepStatus.SKIPPED, Map.of());

        return Map.copyOf(map);
    }

    /**
     * Checks whether a requisition can perform the given trigger from its current status.
     */
    public boolean canTransition(RequisitionStatus current, RequisitionTrigger trigger) {
        return REQUISITION_TRANSITIONS.getOrDefault(current, Map.of()).containsKey(trigger);
    }

    /**
     * Transitions the requisition to the target status defined for the trigger,
     * throwing {@link BusinessRuleException} if the transition is invalid.
     */
    public RequisitionStatus transition(PurchaseRequisition requisition, RequisitionTrigger trigger) {
        RequisitionStatus current = requisition.getStatus();
        RequisitionStatus next = REQUISITION_TRANSITIONS.getOrDefault(current, Map.of()).get(trigger);
        if (next == null) {
            throw new BusinessRuleException(
                    "Invalid requisition transition: cannot apply " + trigger + " from status " + current);
        }
        requisition.setStatus(next);
        return next;
    }

    /**
     * Transitions an approval step to the target status defined for the trigger,
     * throwing {@link BusinessRuleException} if the step transition is invalid.
     */
    public ApprovalStepStatus transitionStep(ApprovalStep step, ApprovalStepTrigger trigger) {
        ApprovalStepStatus current = step.getStatus();
        ApprovalStepStatus next = STEP_TRANSITIONS.getOrDefault(current, Map.of()).get(trigger);
        if (next == null) {
            throw new BusinessRuleException(
                    "Invalid approval step transition: cannot apply " + trigger + " from status " + current);
        }
        step.setStatus(next);
        return next;
    }
}
