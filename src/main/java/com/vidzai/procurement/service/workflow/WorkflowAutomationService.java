package com.vidzai.procurement.service.workflow;

import com.vidzai.procurement.dto.ApprovalStepResponse;
import com.vidzai.procurement.dto.RequisitionResponse;
import com.vidzai.procurement.dto.WorkflowInboxItemResponse;
import com.vidzai.procurement.entity.ApprovalRule;
import com.vidzai.procurement.entity.ApprovalStep;
import com.vidzai.procurement.entity.PurchaseRequisition;
import com.vidzai.procurement.entity.User;
import com.vidzai.procurement.entity.enums.ApprovalStepStatus;
import com.vidzai.procurement.entity.enums.AuditAction;
import com.vidzai.procurement.entity.enums.RequisitionStatus;
import com.vidzai.procurement.entity.enums.RoleName;
import com.vidzai.procurement.exception.BusinessRuleException;
import com.vidzai.procurement.exception.ResourceNotFoundException;
import com.vidzai.procurement.mapper.RequisitionMapper;
import com.vidzai.procurement.repository.ApprovalStepRepository;
import com.vidzai.procurement.repository.PurchaseRequisitionRepository;
import com.vidzai.procurement.repository.UserRepository;
import com.vidzai.procurement.service.AuditLogService;
import com.vidzai.procurement.service.CurrentUserService;
import com.vidzai.procurement.service.RequisitionService;
import com.vidzai.procurement.service.workflow.RequisitionStateMachine.ApprovalStepTrigger;
import com.vidzai.procurement.service.workflow.RequisitionStateMachine.RequisitionTrigger;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Orchestrates purchase requisition approval workflows using {@link RequisitionStateMachine}
 * and {@link ApprovalChainResolver}, handling routing, decisions, reassignment,
 * manual escalation, and scheduled SLA timeout escalation.
 */
@Service
public class WorkflowAutomationService {

    private static final Set<ApprovalStepStatus> ACTIONABLE_STEP_STATUSES = EnumSet.of(
            ApprovalStepStatus.PENDING,
            ApprovalStepStatus.REASSIGNED,
            ApprovalStepStatus.ESCALATED,
            ApprovalStepStatus.TIMED_OUT
    );

    private static final Set<ApprovalStepStatus> TIMEOUT_ELIGIBLE_STATUSES = EnumSet.of(
            ApprovalStepStatus.PENDING,
            ApprovalStepStatus.REASSIGNED
    );

    private static final int DEFAULT_SLA_HOURS = 48;

    private final PurchaseRequisitionRepository requisitionRepository;
    private final ApprovalStepRepository approvalStepRepository;
    private final UserRepository userRepository;
    private final RequisitionService requisitionService;
    private final RequisitionStateMachine stateMachine;
    private final ApprovalChainResolver chainResolver;
    private final RequisitionMapper requisitionMapper;
    private final AuditLogService auditLogService;
    private final CurrentUserService currentUserService;

    public WorkflowAutomationService(
            PurchaseRequisitionRepository requisitionRepository,
            ApprovalStepRepository approvalStepRepository,
            UserRepository userRepository,
            RequisitionService requisitionService,
            RequisitionStateMachine stateMachine,
            ApprovalChainResolver chainResolver,
            RequisitionMapper requisitionMapper,
            AuditLogService auditLogService,
            CurrentUserService currentUserService
    ) {
        this.requisitionRepository = requisitionRepository;
        this.approvalStepRepository = approvalStepRepository;
        this.userRepository = userRepository;
        this.requisitionService = requisitionService;
        this.stateMachine = stateMachine;
        this.chainResolver = chainResolver;
        this.requisitionMapper = requisitionMapper;
        this.auditLogService = auditLogService;
        this.currentUserService = currentUserService;
    }

    /**
     * Submits a requisition and generates its ordered {@link ApprovalStep} chain
     * from active approval rules, activating the first approval level.
     *
     * @param requisitionId requisition primary key
     * @param actorUsername optional acting username
     * @return routed {@link RequisitionResponse} in {@code PENDING_APPROVAL}
     */
    @Transactional
    public RequisitionResponse submitAndRoute(Long requisitionId, String actorUsername) {
        requisitionService.submitRequisition(requisitionId, actorUsername);

        PurchaseRequisition requisition = findRequisitionOrThrow(requisitionId);
        if (!requisition.getApprovalSteps().isEmpty()) {
            requisition.getApprovalSteps().clear();
            requisitionRepository.saveAndFlush(requisition);
        }

        List<ApprovalRule> rules = chainResolver.resolveChain(requisition);
        Long deptId = requisition.getDepartment().getId();
        Instant now = Instant.now();

        for (int i = 0; i < rules.size(); i++) {
            ApprovalRule rule = rules.get(i);
            ApprovalStep step = new ApprovalStep();
            step.setRequisition(requisition);
            step.setApprovalRule(rule);
            step.setLevelOrder(rule.getLevelOrder());
            step.setRequiredRole(rule.getApproverRole());
            step.setStatus(ApprovalStepStatus.PENDING);

            if (i == 0) {
                step.setAssignedApprover(resolveApproverForRole(rule.getApproverRole(), deptId));
                step.setDueAt(now.plus(resolveSlaHours(rule), ChronoUnit.HOURS));
            }
            requisition.getApprovalSteps().add(step);
        }

        stateMachine.transition(requisition, RequisitionTrigger.ROUTE_TO_APPROVAL);
        PurchaseRequisition saved = requisitionRepository.save(requisition);

        User actor = currentUserService.resolveActor(actorUsername, saved.getRequester().getUsername());
        auditLogService.record("PURCHASE_REQUISITION", saved.getId(), AuditAction.STATUS_CHANGE, actor,
                "Routed requisition " + saved.getRequisitionNumber() + " across " + rules.size() + " approval level(s)");
        return requisitionMapper.toResponse(saved);
    }

    /**
     * Lists currently actionable approval steps assigned to the resolved user or their roles.
     *
     * @param actorUsername optional acting username
     * @return list of {@link WorkflowInboxItemResponse}
     */
    @Transactional(readOnly = true)
    public List<WorkflowInboxItemResponse> getPendingInbox(String actorUsername) {
        User user = currentUserService.resolveActor(actorUsername, "approver.it");
        Set<RoleName> roles = user.getRoles().stream()
                .map(r -> r.getName())
                .collect(java.util.stream.Collectors.toSet());

        if (roles.isEmpty()) {
            return List.of();
        }

        return approvalStepRepository.findInboxSteps(user.getId(), roles, ACTIONABLE_STEP_STATUSES).stream()
                .map(this::toInboxItem)
                .toList();
    }

    /**
     * Returns the ordered approval timeline for a requisition.
     *
     * @param requisitionId requisition primary key
     * @return ordered list of {@link ApprovalStepResponse}
     */
    @Transactional(readOnly = true)
    public List<ApprovalStepResponse> getApprovalTimeline(Long requisitionId) {
        findRequisitionOrThrow(requisitionId);
        return approvalStepRepository.findByRequisitionIdOrderByLevelOrderAsc(requisitionId).stream()
                .map(requisitionMapper::toApprovalStepResponse)
                .toList();
    }

    /**
     * Approves the active workflow step and advances to the next level or marks the
     * requisition {@code APPROVED} if it was the final level.
     *
     * @param stepId        approval step primary key
     * @param actorUsername optional acting username
     * @param comments      optional approval comments
     * @return updated {@link RequisitionResponse}
     */
    @Transactional
    public RequisitionResponse approveStep(Long stepId, String actorUsername, String comments) {
        ApprovalStep step = findStepOrThrow(stepId);
        PurchaseRequisition requisition = step.getRequisition();
        ensureCurrentActiveStep(step, requisition);

        User actor = resolveAuthorizedApprover(step, actorUsername);
        stateMachine.transitionStep(step, ApprovalStepTrigger.APPROVE);
        step.setActedBy(actor);
        step.setActedAt(Instant.now());
        step.setComments(comments);

        ApprovalStep nextStep = findNextPendingStep(requisition, step.getLevelOrder());
        if (nextStep != null) {
            nextStep.setAssignedApprover(resolveApproverForRole(
                    nextStep.getRequiredRole(), requisition.getDepartment().getId()));
            nextStep.setDueAt(Instant.now().plus(resolveSlaHours(nextStep.getApprovalRule()), ChronoUnit.HOURS));
            stateMachine.transition(requisition, RequisitionTrigger.ADVANCE_LEVEL);
        } else {
            stateMachine.transition(requisition, RequisitionTrigger.COMPLETE_APPROVAL);
            requisition.setApprovedAt(Instant.now());
        }

        PurchaseRequisition saved = requisitionRepository.save(requisition);
        auditLogService.record("APPROVAL_STEP", step.getId(), AuditAction.APPROVE, actor,
                "Approved level " + step.getLevelOrder() + " for " + saved.getRequisitionNumber()
                        + (comments != null && !comments.isBlank() ? " — " + comments : ""));
        return requisitionMapper.toResponse(saved);
    }

    /**
     * Rejects the active workflow step, skips remaining steps, and marks the requisition {@code REJECTED}.
     *
     * @param stepId        approval step primary key
     * @param actorUsername optional acting username
     * @param reason        mandatory rejection reason
     * @return updated {@link RequisitionResponse}
     */
    @Transactional
    public RequisitionResponse rejectStep(Long stepId, String actorUsername, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessRuleException("Rejection reason is required");
        }
        ApprovalStep step = findStepOrThrow(stepId);
        PurchaseRequisition requisition = step.getRequisition();
        ensureCurrentActiveStep(step, requisition);

        User actor = resolveAuthorizedApprover(step, actorUsername);
        stateMachine.transitionStep(step, ApprovalStepTrigger.REJECT);
        step.setActedBy(actor);
        step.setActedAt(Instant.now());
        step.setComments(reason.trim());

        skipRemainingSteps(requisition, step.getLevelOrder(), "Skipped due to rejection at level " + step.getLevelOrder());
        stateMachine.transition(requisition, RequisitionTrigger.REJECT);
        requisition.setRejectionReason(reason.trim());

        PurchaseRequisition saved = requisitionRepository.save(requisition);
        auditLogService.record("APPROVAL_STEP", step.getId(), AuditAction.REJECT, actor,
                "Rejected level " + step.getLevelOrder() + " for " + saved.getRequisitionNumber() + " — " + reason.trim());
        return requisitionMapper.toResponse(saved);
    }

    /**
     * Returns the requisition to the requester for revisions, skipping remaining pending steps.
     *
     * @param stepId        approval step primary key
     * @param actorUsername optional acting username
     * @param comments      mandatory instructions for revision
     * @return updated {@link RequisitionResponse} in {@code RETURNED_FOR_CHANGES}
     */
    @Transactional
    public RequisitionResponse returnForChanges(Long stepId, String actorUsername, String comments) {
        if (comments == null || comments.isBlank()) {
            throw new BusinessRuleException("Comments are required when returning a requisition for changes");
        }
        ApprovalStep step = findStepOrThrow(stepId);
        PurchaseRequisition requisition = step.getRequisition();
        ensureCurrentActiveStep(step, requisition);

        User actor = resolveAuthorizedApprover(step, actorUsername);
        stateMachine.transitionStep(step, ApprovalStepTrigger.RETURN);
        step.setActedBy(actor);
        step.setActedAt(Instant.now());
        step.setComments(comments.trim());

        skipRemainingSteps(requisition, step.getLevelOrder(), "Skipped due to return for changes");
        stateMachine.transition(requisition, RequisitionTrigger.RETURN_FOR_CHANGES);
        requisition.setRejectionReason(comments.trim());

        PurchaseRequisition saved = requisitionRepository.save(requisition);
        auditLogService.record("APPROVAL_STEP", step.getId(), AuditAction.RETURN_FOR_CHANGES, actor,
                "Returned " + saved.getRequisitionNumber() + " for changes — " + comments.trim());
        return requisitionMapper.toResponse(saved);
    }

    /**
     * Reassigns or delegates an active approval step to another active user.
     *
     * @param stepId           approval step primary key
     * @param actorUsername    optional acting username
     * @param targetApproverId target delegate user ID
     * @param reason           optional reassignment note
     * @return updated {@link RequisitionResponse}
     */
    @Transactional
    public RequisitionResponse reassignStep(
            Long stepId,
            String actorUsername,
            Long targetApproverId,
            String reason
    ) {
        ApprovalStep step = findStepOrThrow(stepId);
        PurchaseRequisition requisition = step.getRequisition();
        ensureCurrentActiveStep(step, requisition);

        User targetUser = userRepository.findById(targetApproverId)
                .orElseThrow(() -> new ResourceNotFoundException("Target approver not found with id: " + targetApproverId));
        if (!targetUser.isActive()) {
            throw new BusinessRuleException("Target approver is inactive: " + targetUser.getUsername());
        }
        if (targetUser.getId().equals(requisition.getRequester().getId())) {
            throw new BusinessRuleException("Cannot reassign approval step to the requisition requester");
        }
        if (step.getAssignedApprover() != null && step.getAssignedApprover().getId().equals(targetUser.getId())) {
            throw new BusinessRuleException("Step is already assigned to " + targetUser.getUsername());
        }

        User actor = currentUserService.resolveActor(actorUsername, "proc.manager");
        User previousApprover = step.getAssignedApprover() != null ? step.getAssignedApprover() : actor;

        stateMachine.transitionStep(step, ApprovalStepTrigger.REASSIGN);
        step.setDelegatedFrom(previousApprover);
        step.setAssignedApprover(targetUser);
        if (reason != null && !reason.isBlank()) {
            step.setComments("Reassigned to " + targetUser.getUsername() + ": " + reason.trim());
        }
        stateMachine.transition(requisition, RequisitionTrigger.REASSIGN);

        PurchaseRequisition saved = requisitionRepository.save(requisition);
        auditLogService.record("APPROVAL_STEP", step.getId(), AuditAction.REASSIGN, actor,
                "Reassigned level " + step.getLevelOrder() + " from " + previousApprover.getUsername()
                        + " to " + targetUser.getUsername());
        return requisitionMapper.toResponse(saved);
    }

    /**
     * Escalates an active approval step to the rule's escalation role (or fallback manager/admin).
     *
     * @param stepId        approval step primary key
     * @param actorUsername optional acting username
     * @param reason        optional escalation reason
     * @return updated {@link RequisitionResponse}
     */
    @Transactional
    public RequisitionResponse escalateStep(Long stepId, String actorUsername, String reason) {
        ApprovalStep step = findStepOrThrow(stepId);
        PurchaseRequisition requisition = step.getRequisition();
        ensureCurrentActiveStep(step, requisition);

        User actor = currentUserService.resolveActor(actorUsername, "proc.manager");
        applyEscalation(step, requisition, actor, reason != null && !reason.isBlank() ? reason.trim() : "Manual escalation");

        PurchaseRequisition saved = requisitionRepository.save(requisition);
        return requisitionMapper.toResponse(saved);
    }

    /**
     * Scheduled job that detects overdue {@code PENDING} or {@code REASSIGNED} approval steps
     * and escalates them once without duplicate processing.
     *
     * @return number of timed-out steps processed
     */
    @Scheduled(fixedDelayString = "${procurement.workflow.escalation-check-ms:60000}")
    @Transactional
    public int processTimedOutSteps() {
        List<ApprovalStep> overdue = approvalStepRepository.findByStatusInAndDueAtBefore(
                TIMEOUT_ELIGIBLE_STATUSES, Instant.now());

        int processed = 0;
        for (ApprovalStep step : overdue) {
            PurchaseRequisition requisition = step.getRequisition();
            if (requisition.getStatus() != RequisitionStatus.PENDING_APPROVAL
                    && requisition.getStatus() != RequisitionStatus.ESCALATED) {
                step.setDueAt(null);
                continue;
            }

            RoleName escalationRole = resolveEscalationRole(step);
            if (escalationRole != null && escalationRole != step.getRequiredRole()) {
                applyEscalation(step, requisition, null, "SLA timeout reached; auto-escalated to " + escalationRole);
                auditLogService.record("APPROVAL_STEP", step.getId(), AuditAction.TIMEOUT, null,
                        "Step level " + step.getLevelOrder() + " timed out and escalated to " + escalationRole);
            } else {
                stateMachine.transitionStep(step, ApprovalStepTrigger.TIMEOUT);
                step.setDueAt(null);
                step.setComments("SLA timeout reached; awaiting administrative action");
                stateMachine.transition(requisition, RequisitionTrigger.ESCALATE);
                auditLogService.record("APPROVAL_STEP", step.getId(), AuditAction.TIMEOUT, null,
                        "Step level " + step.getLevelOrder() + " timed out with no higher escalation role");
            }
            requisitionRepository.save(requisition);
            processed++;
        }
        return processed;
    }

    private void applyEscalation(
            ApprovalStep step,
            PurchaseRequisition requisition,
            User actor,
            String reason
    ) {
        RoleName targetRole = resolveEscalationRole(step);
        stateMachine.transitionStep(step, ApprovalStepTrigger.ESCALATE);
        step.setRequiredRole(targetRole);
        step.setAssignedApprover(resolveApproverForRole(targetRole, requisition.getDepartment().getId()));
        step.setDueAt(null);
        step.setComments(reason);
        stateMachine.transition(requisition, RequisitionTrigger.ESCALATE);

        auditLogService.record("APPROVAL_STEP", step.getId(), AuditAction.ESCALATE, actor,
                "Escalated level " + step.getLevelOrder() + " for " + requisition.getRequisitionNumber()
                        + " to " + targetRole + " — " + reason);
    }

    private RoleName resolveEscalationRole(ApprovalStep step) {
        ApprovalRule rule = step.getApprovalRule();
        if (rule != null && rule.getEscalationRole() != null) {
            return rule.getEscalationRole();
        }
        if (step.getRequiredRole() != RoleName.PROCUREMENT_MANAGER && step.getRequiredRole() != RoleName.ADMIN) {
            return RoleName.PROCUREMENT_MANAGER;
        }
        return RoleName.ADMIN;
    }

    private void ensureCurrentActiveStep(ApprovalStep step, PurchaseRequisition requisition) {
        if (!ACTIONABLE_STEP_STATUSES.contains(step.getStatus())) {
            throw new BusinessRuleException(
                    "Approval step " + step.getId() + " is already finalized with status " + step.getStatus());
        }
        boolean earlierOpenExists = requisition.getApprovalSteps().stream()
                .anyMatch(other -> other.getLevelOrder() < step.getLevelOrder()
                        && ACTIONABLE_STEP_STATUSES.contains(other.getStatus()));
        if (earlierOpenExists) {
            throw new BusinessRuleException(
                    "Cannot act on level " + step.getLevelOrder() + " before earlier approval levels complete");
        }
    }

    private User resolveAuthorizedApprover(ApprovalStep step, String actorUsername) {
        String fallback = step.getAssignedApprover() != null
                ? step.getAssignedApprover().getUsername()
                : "approver.it";
        User actor = currentUserService.resolveActor(actorUsername, fallback);

        boolean isAdmin = actor.getRoles().stream().anyMatch(r -> r.getName() == RoleName.ADMIN);
        if (isAdmin) {
            return actor;
        }
        if (step.getAssignedApprover() != null) {
            if (!step.getAssignedApprover().getId().equals(actor.getId())) {
                throw new BusinessRuleException(
                        "User " + actor.getUsername() + " is not the assigned approver for step " + step.getId());
            }
            return actor;
        }
        boolean hasRequiredRole = actor.getRoles().stream().anyMatch(r -> r.getName() == step.getRequiredRole());
        if (!hasRequiredRole) {
            throw new BusinessRuleException(
                    "User " + actor.getUsername() + " lacks required role " + step.getRequiredRole());
        }
        return actor;
    }

    private User resolveApproverForRole(RoleName roleName, Long departmentId) {
        List<User> candidates = userRepository.findByRoles_NameAndActiveTrue(roleName);
        if (candidates.isEmpty()) {
            return null;
        }
        return candidates.stream()
                .filter(u -> u.getDepartment() != null && u.getDepartment().getId().equals(departmentId))
                .findFirst()
                .orElse(candidates.get(0));
    }

    private ApprovalStep findNextPendingStep(PurchaseRequisition requisition, int currentLevel) {
        return requisition.getApprovalSteps().stream()
                .filter(s -> s.getLevelOrder() > currentLevel && s.getStatus() == ApprovalStepStatus.PENDING)
                .findFirst()
                .orElse(null);
    }

    private void skipRemainingSteps(PurchaseRequisition requisition, int actedLevel, String comment) {
        Instant now = Instant.now();
        for (ApprovalStep other : requisition.getApprovalSteps()) {
            if (other.getLevelOrder() > actedLevel && ACTIONABLE_STEP_STATUSES.contains(other.getStatus())) {
                stateMachine.transitionStep(other, ApprovalStepTrigger.SKIP);
                other.setActedAt(now);
                other.setComments(comment);
            }
        }
    }

    private int resolveSlaHours(ApprovalRule rule) {
        return rule != null && rule.getSlaHours() != null ? rule.getSlaHours() : DEFAULT_SLA_HOURS;
    }

    private WorkflowInboxItemResponse toInboxItem(ApprovalStep step) {
        PurchaseRequisition req = step.getRequisition();
        return new WorkflowInboxItemResponse(
                step.getId(),
                req.getId(),
                req.getRequisitionNumber(),
                req.getTitle(),
                req.getRequester().getUsername(),
                req.getDepartment().getName(),
                req.getTotalAmount(),
                req.getCurrency(),
                step.getLevelOrder(),
                step.getRequiredRole(),
                step.getAssignedApprover() != null ? step.getAssignedApprover().getUsername() : null,
                step.getStatus(),
                req.getStatus(),
                step.getDueAt()
        );
    }

    private PurchaseRequisition findRequisitionOrThrow(Long id) {
        return requisitionRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Purchase requisition not found with id: " + id));
    }

    private ApprovalStep findStepOrThrow(Long stepId) {
        return approvalStepRepository.findById(stepId)
                .orElseThrow(() -> new ResourceNotFoundException("Approval step not found with id: " + stepId));
    }
}
