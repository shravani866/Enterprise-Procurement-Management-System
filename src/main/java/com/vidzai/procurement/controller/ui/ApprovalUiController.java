package com.vidzai.procurement.controller.ui;

import com.vidzai.procurement.dto.WorkflowInboxItemResponse;
import com.vidzai.procurement.service.workflow.WorkflowAutomationService;
import jakarta.servlet.http.HttpSession;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

@Controller
@PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT_MANAGER', 'APPROVER')")
@RequestMapping("/ui/approvals")
public class ApprovalUiController {

    private final WorkflowAutomationService workflowAutomationService;

    public ApprovalUiController(WorkflowAutomationService workflowAutomationService) {
        this.workflowAutomationService = workflowAutomationService;
    }

    @GetMapping
    public String viewPendingInbox(HttpSession session, Model model) {
        String activeUser = UiSessionAdvice.resolveActiveUsername(session);
        List<WorkflowInboxItemResponse> inboxItems = workflowAutomationService.getPendingInbox(activeUser);
        model.addAttribute("inboxItems", inboxItems);
        return "approvals/inbox";
    }
}
