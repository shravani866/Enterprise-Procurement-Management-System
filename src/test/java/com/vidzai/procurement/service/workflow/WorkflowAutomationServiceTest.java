package com.vidzai.procurement.service.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.vidzai.procurement.dto.RequisitionResponse;
import com.vidzai.procurement.entity.ApprovalRule;
import com.vidzai.procurement.entity.ApprovalStep;
import com.vidzai.procurement.entity.Department;
import com.vidzai.procurement.entity.ProcurementCategory;
import com.vidzai.procurement.entity.PurchaseRequisition;
import com.vidzai.procurement.entity.Role;
import com.vidzai.procurement.entity.User;
import com.vidzai.procurement.entity.enums.ApprovalStepStatus;
import com.vidzai.procurement.entity.enums.AuditAction;
import com.vidzai.procurement.entity.enums.RequisitionStatus;
import com.vidzai.procurement.entity.enums.RoleName;
import com.vidzai.procurement.exception.BusinessRuleException;
import com.vidzai.procurement.mapper.RequisitionMapper;
import com.vidzai.procurement.repository.ApprovalRuleRepository;
import com.vidzai.procurement.repository.ApprovalStepRepository;
import com.vidzai.procurement.repository.PurchaseRequisitionRepository;
import com.vidzai.procurement.repository.UserRepository;
import com.vidzai.procurement.service.AuditLogService;
import com.vidzai.procurement.service.CurrentUserService;
import com.vidzai.procurement.service.RequisitionService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class WorkflowAutomationServiceTest {

    @Mock
    private PurchaseRequisitionRepository requisitionRepository;
    @Mock
    private ApprovalStepRepository approvalStepRepository;
    @Mock
    private ApprovalRuleRepository approvalRuleRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private RequisitionService requisitionService;
    @Mock
    private AuditLogService auditLogService;
    @Mock
    private CurrentUserService currentUserService;

    private RequisitionStateMachine stateMachine;
    private ApprovalChainResolver chainResolver;
    private WorkflowAutomationService workflowService;

    private Department itDept;
    private ProcurementCategory hwCategory;
    private User requester;
    private User approver;
    private User manager;
    private User delegateApprover;

    @BeforeEach
    void setUp() {
        stateMachine = new RequisitionStateMachine();
        chainResolver = new ApprovalChainResolver(approvalRuleRepository);
        workflowService = new WorkflowAutomationService(
                requisitionRepository,
                approvalStepRepository,
                userRepository,
                requisitionService,
                stateMachine,
                chainResolver,
                new RequisitionMapper(),
                auditLogService,
                currentUserService
        );

        itDept = new Department();
        itDept.setId(1L);
        itDept.setCode("IT");
        itDept.setName("Information Technology");

        hwCategory = new ProcurementCategory();
        hwCategory.setId(1L);
        hwCategory.setCode("IT_HW");
        hwCategory.setName("IT Hardware");

        requester = user(4L, "requester.it", RoleName.REQUESTER);
        approver = user(3L, "approver.it", RoleName.APPROVER);
        manager = user(2L, "proc.manager", RoleName.PROCUREMENT_MANAGER);
        delegateApprover = user(7L, "delegate.approver", RoleName.APPROVER);
    }

    @Test
    void singleLevelApprovalCompletesRequisition() {
        PurchaseRequisition req = buildRequisition(10L, new BigDecimal("2500.00"), RequisitionStatus.SUBMITTED);
        ApprovalRule level1 = rule(1L, "L1", 1, RoleName.APPROVER, RoleName.PROCUREMENT_MANAGER, "0.00", "5000.00", null, null);

        when(requisitionRepository.findById(10L)).thenReturn(Optional.of(req));
        when(approvalRuleRepository.findByActiveTrueOrderByLevelOrderAscIdAsc()).thenReturn(List.of(level1));
        when(userRepository.findByRoles_NameAndActiveTrue(RoleName.APPROVER)).thenReturn(List.of(approver));
        when(requisitionRepository.save(any(PurchaseRequisition.class))).thenAnswer(inv -> inv.getArgument(0));
        when(currentUserService.resolveActor("requester.it", "requester.it")).thenReturn(requester);

        RequisitionResponse routed = workflowService.submitAndRoute(10L, "requester.it");

        assertThat(routed.status()).isEqualTo(RequisitionStatus.PENDING_APPROVAL);
        assertThat(routed.approvalSteps()).hasSize(1);
        ApprovalStep step1 = req.getApprovalSteps().get(0);
        step1.setId(101L);
        assertThat(step1.getAssignedApprover().getUsername()).isEqualTo("approver.it");
        assertThat(step1.getDueAt()).isNotNull();

        when(approvalStepRepository.findById(101L)).thenReturn(Optional.of(step1));
        when(currentUserService.resolveActor("approver.it", "approver.it")).thenReturn(approver);

        RequisitionResponse approved = workflowService.approveStep(101L, "approver.it", "Approved within budget");
        assertThat(approved.status()).isEqualTo(RequisitionStatus.APPROVED);
        assertThat(approved.approvedAt()).isNotNull();
        assertThat(step1.getStatus()).isEqualTo(ApprovalStepStatus.APPROVED);
        assertThat(step1.getComments()).isEqualTo("Approved within budget");
    }

    @Test
    void multiLevelApprovalProgressesInOrderAndBlocksDuplicateOrOutOfOrderApproval() {
        PurchaseRequisition req = buildRequisition(20L, new BigDecimal("12000.00"), RequisitionStatus.SUBMITTED);
        ApprovalRule level1 = rule(1L, "L1", 1, RoleName.APPROVER, RoleName.PROCUREMENT_MANAGER, "5000.01", null, null, null);
        ApprovalRule level2 = rule(2L, "L2", 2, RoleName.PROCUREMENT_MANAGER, RoleName.ADMIN, "5000.01", "25000.00", null, null);

        when(requisitionRepository.findById(20L)).thenReturn(Optional.of(req));
        when(approvalRuleRepository.findByActiveTrueOrderByLevelOrderAscIdAsc()).thenReturn(List.of(level1, level2));
        when(userRepository.findByRoles_NameAndActiveTrue(RoleName.APPROVER)).thenReturn(List.of(approver));
        when(userRepository.findByRoles_NameAndActiveTrue(RoleName.PROCUREMENT_MANAGER)).thenReturn(List.of(manager));
        when(requisitionRepository.save(any(PurchaseRequisition.class))).thenAnswer(inv -> inv.getArgument(0));
        when(currentUserService.resolveActor("requester.it", "requester.it")).thenReturn(requester);

        workflowService.submitAndRoute(20L, "requester.it");

        ApprovalStep step1 = req.getApprovalSteps().get(0);
        ApprovalStep step2 = req.getApprovalSteps().get(1);
        step1.setId(201L);
        step2.setId(202L);
        assertThat(step2.getDueAt()).isNull();

        // Out-of-order attempt on level 2 must fail
        when(approvalStepRepository.findById(202L)).thenReturn(Optional.of(step2));
        assertThatThrownBy(() -> workflowService.approveStep(202L, "proc.manager", "Skip L1"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("before earlier approval levels complete");

        // Approve level 1 -> advances to level 2
        when(approvalStepRepository.findById(201L)).thenReturn(Optional.of(step1));
        when(currentUserService.resolveActor("approver.it", "approver.it")).thenReturn(approver);
        RequisitionResponse afterL1 = workflowService.approveStep(201L, "approver.it", "L1 OK");

        assertThat(afterL1.status()).isEqualTo(RequisitionStatus.PENDING_APPROVAL);
        assertThat(step2.getDueAt()).isNotNull();
        assertThat(step2.getAssignedApprover().getUsername()).isEqualTo("proc.manager");

        // Duplicate approval on already approved step 1 must fail
        assertThatThrownBy(() -> workflowService.approveStep(201L, "approver.it", "Duplicate"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("already finalized");

        // Approve level 2 -> completes requisition
        when(currentUserService.resolveActor("proc.manager", "proc.manager")).thenReturn(manager);
        RequisitionResponse afterL2 = workflowService.approveStep(202L, "proc.manager", "L2 OK");
        assertThat(afterL2.status()).isEqualTo(RequisitionStatus.APPROVED);
    }

    @Test
    void rejectionAndReturnForChangesSkipRemainingSteps() {
        PurchaseRequisition req = buildRequisition(30L, new BigDecimal("10000.00"), RequisitionStatus.PENDING_APPROVAL);
        ApprovalStep step1 = step(301L, req, 1, RoleName.APPROVER, approver, ApprovalStepStatus.PENDING);
        ApprovalStep step2 = step(302L, req, 2, RoleName.PROCUREMENT_MANAGER, null, ApprovalStepStatus.PENDING);
        req.getApprovalSteps().addAll(List.of(step1, step2));

        when(approvalStepRepository.findById(301L)).thenReturn(Optional.of(step1));
        when(currentUserService.resolveActor("approver.it", "approver.it")).thenReturn(approver);
        when(requisitionRepository.save(any(PurchaseRequisition.class))).thenAnswer(inv -> inv.getArgument(0));

        RequisitionResponse rejected = workflowService.rejectStep(301L, "approver.it", "Exceeds quarterly cap");
        assertThat(rejected.status()).isEqualTo(RequisitionStatus.REJECTED);
        assertThat(rejected.rejectionReason()).isEqualTo("Exceeds quarterly cap");
        assertThat(step1.getStatus()).isEqualTo(ApprovalStepStatus.REJECTED);
        assertThat(step2.getStatus()).isEqualTo(ApprovalStepStatus.SKIPPED);

        // Return for changes scenario
        PurchaseRequisition req2 = buildRequisition(31L, new BigDecimal("10000.00"), RequisitionStatus.PENDING_APPROVAL);
        ApprovalStep rStep1 = step(311L, req2, 1, RoleName.APPROVER, approver, ApprovalStepStatus.PENDING);
        ApprovalStep rStep2 = step(312L, req2, 2, RoleName.PROCUREMENT_MANAGER, null, ApprovalStepStatus.PENDING);
        req2.getApprovalSteps().addAll(List.of(rStep1, rStep2));
        when(approvalStepRepository.findById(311L)).thenReturn(Optional.of(rStep1));

        RequisitionResponse returned = workflowService.returnForChanges(311L, "approver.it", "Attach vendor quote");
        assertThat(returned.status()).isEqualTo(RequisitionStatus.RETURNED_FOR_CHANGES);
        assertThat(rStep1.getStatus()).isEqualTo(ApprovalStepStatus.RETURNED);
        assertThat(rStep2.getStatus()).isEqualTo(ApprovalStepStatus.SKIPPED);
    }

    @Test
    void missingOrConflictingApprovalRulesThrowBusinessRuleException() {
        PurchaseRequisition req = buildRequisition(40L, new BigDecimal("500.00"), RequisitionStatus.SUBMITTED);
        when(requisitionRepository.findById(40L)).thenReturn(Optional.of(req));
        when(approvalRuleRepository.findByActiveTrueOrderByLevelOrderAscIdAsc()).thenReturn(List.of());

        assertThatThrownBy(() -> workflowService.submitAndRoute(40L, "requester.it"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("No active approval rules found");

        ApprovalRule conflictA = rule(11L, "Conflict A", 1, RoleName.APPROVER, null, "0.00", "1000.00", null, null);
        ApprovalRule conflictB = rule(12L, "Conflict B", 1, RoleName.PROCUREMENT_MANAGER, null, "0.00", "1000.00", null, null);
        when(approvalRuleRepository.findByActiveTrueOrderByLevelOrderAscIdAsc()).thenReturn(List.of(conflictA, conflictB));

        assertThatThrownBy(() -> workflowService.submitAndRoute(40L, "requester.it"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Conflicting active approval rules");
    }

    @Test
    void reassignmentAndScheduledTimeoutEscalationWorkWithoutDuplicateProcessing() {
        PurchaseRequisition req = buildRequisition(50L, new BigDecimal("3000.00"), RequisitionStatus.PENDING_APPROVAL);
        ApprovalRule rule = rule(1L, "L1", 1, RoleName.APPROVER, RoleName.PROCUREMENT_MANAGER, "0.00", "5000.00", null, null);
        ApprovalStep step1 = step(501L, req, 1, RoleName.APPROVER, approver, ApprovalStepStatus.PENDING);
        step1.setApprovalRule(rule);
        step1.setDueAt(Instant.now().minus(2, ChronoUnit.HOURS));
        req.getApprovalSteps().add(step1);

        // Reassign / delegate to another approver
        when(approvalStepRepository.findById(501L)).thenReturn(Optional.of(step1));
        when(userRepository.findById(7L)).thenReturn(Optional.of(delegateApprover));
        when(currentUserService.resolveActor("proc.manager", "proc.manager")).thenReturn(manager);
        when(requisitionRepository.save(any(PurchaseRequisition.class))).thenAnswer(inv -> inv.getArgument(0));

        RequisitionResponse reassigned = workflowService.reassignStep(501L, "proc.manager", 7L, "Primary on leave");
        assertThat(reassigned.status()).isEqualTo(RequisitionStatus.PENDING_APPROVAL);
        assertThat(step1.getStatus()).isEqualTo(ApprovalStepStatus.REASSIGNED);
        assertThat(step1.getDelegatedFrom().getUsername()).isEqualTo("approver.it");
        assertThat(step1.getAssignedApprover().getUsername()).isEqualTo("delegate.approver");

        // Timeout escalation processes the overdue REASSIGNED step once
        when(approvalStepRepository.findByStatusInAndDueAtBefore(any(), any())).thenReturn(List.of(step1));
        when(userRepository.findByRoles_NameAndActiveTrue(RoleName.PROCUREMENT_MANAGER)).thenReturn(List.of(manager));

        int escalatedCount = workflowService.processTimedOutSteps();
        assertThat(escalatedCount).isEqualTo(1);
        assertThat(step1.getStatus()).isEqualTo(ApprovalStepStatus.ESCALATED);
        assertThat(step1.getRequiredRole()).isEqualTo(RoleName.PROCUREMENT_MANAGER);
        assertThat(step1.getDueAt()).isNull();
        assertThat(req.getStatus()).isEqualTo(RequisitionStatus.ESCALATED);
        verify(auditLogService).record(eq("APPROVAL_STEP"), eq(501L), eq(AuditAction.TIMEOUT), eq(null), any());

        // Second run finds nothing overdue
        when(approvalStepRepository.findByStatusInAndDueAtBefore(any(), any())).thenReturn(List.of());
        assertThat(workflowService.processTimedOutSteps()).isEqualTo(0);
    }

    @Test
    void invalidStateMachineTransitionsThrowBusinessRuleException() {
        PurchaseRequisition rejected = buildRequisition(80L, BigDecimal.TEN, RequisitionStatus.REJECTED);
        assertThatThrownBy(() -> stateMachine.transition(rejected, RequisitionStateMachine.RequisitionTrigger.COMPLETE_APPROVAL))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Invalid requisition transition");

        ApprovalStep approvedStep = new ApprovalStep();
        approvedStep.setStatus(ApprovalStepStatus.APPROVED);
        assertThatThrownBy(() -> stateMachine.transitionStep(approvedStep, RequisitionStateMachine.ApprovalStepTrigger.REJECT))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Invalid approval step transition");
    }

    private User user(Long id, String username, RoleName roleName) {
        User u = new User();
        u.setId(id);
        u.setUsername(username);
        u.setFullName(username);
        u.setDepartment(itDept);
        u.setActive(true);
        Role role = new Role();
        role.setName(roleName);
        u.setRoles(Set.of(role));
        return u;
    }

    private ApprovalRule rule(
            Long id,
            String name,
            int levelOrder,
            RoleName approverRole,
            RoleName escalationRole,
            String min,
            String max,
            Department dept,
            ProcurementCategory cat
    ) {
        ApprovalRule rule = new ApprovalRule();
        rule.setId(id);
        rule.setName(name);
        rule.setLevelOrder(levelOrder);
        rule.setApproverRole(approverRole);
        rule.setEscalationRole(escalationRole);
        rule.setMinAmount(new BigDecimal(min));
        rule.setMaxAmount(max != null ? new BigDecimal(max) : null);
        rule.setDepartment(dept);
        rule.setCategory(cat);
        rule.setSlaHours(24);
        rule.setActive(true);
        return rule;
    }

    private PurchaseRequisition buildRequisition(Long id, BigDecimal totalAmount, RequisitionStatus status) {
        PurchaseRequisition req = new PurchaseRequisition();
        req.setId(id);
        req.setRequisitionNumber("REQ-2026-" + id);
        req.setTitle("Workflow Test Requisition " + id);
        req.setRequester(requester);
        req.setDepartment(itDept);
        req.setCategory(hwCategory);
        req.setTotalAmount(totalAmount);
        req.setCurrency("USD");
        req.setStatus(status);
        return req;
    }

    private ApprovalStep step(
            Long id,
            PurchaseRequisition req,
            int levelOrder,
            RoleName role,
            User assigned,
            ApprovalStepStatus status
    ) {
        ApprovalStep step = new ApprovalStep();
        step.setId(id);
        step.setRequisition(req);
        step.setLevelOrder(levelOrder);
        step.setRequiredRole(role);
        step.setAssignedApprover(assigned);
        step.setStatus(status);
        return step;
    }
}
