package com.vidzai.procurement.controller.ui;

import com.vidzai.procurement.dto.CategoryResponse;
import com.vidzai.procurement.dto.DepartmentResponse;
import com.vidzai.procurement.dto.RequisitionResponse;
import com.vidzai.procurement.dto.SupplierResponse;
import com.vidzai.procurement.dto.WorkflowInboxItemResponse;
import com.vidzai.procurement.entity.enums.RequisitionStatus;
import com.vidzai.procurement.entity.enums.SupplierStatus;
import com.vidzai.procurement.exception.ResourceNotFoundException;
import com.vidzai.procurement.service.MasterDataService;
import com.vidzai.procurement.service.RequisitionService;
import com.vidzai.procurement.service.SupplierService;
import com.vidzai.procurement.service.workflow.WorkflowAutomationService;
import jakarta.servlet.http.HttpSession;
import java.util.List;
import java.util.Locale;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/ui/requisitions")
public class RequisitionUiController {

    private final RequisitionService requisitionService;
    private final MasterDataService masterDataService;
    private final SupplierService supplierService;
    private final WorkflowAutomationService workflowAutomationService;

    public RequisitionUiController(
            RequisitionService requisitionService,
            MasterDataService masterDataService,
            SupplierService supplierService,
            WorkflowAutomationService workflowAutomationService
    ) {
        this.requisitionService = requisitionService;
        this.masterDataService = masterDataService;
        this.supplierService = supplierService;
        this.workflowAutomationService = workflowAutomationService;
    }

    @GetMapping
    public String listRequisitions(
            @RequestParam(defaultValue = "true") boolean mine,
            @RequestParam(required = false) RequisitionStatus status,
            @RequestParam(required = false) String q,
            HttpSession session,
            Model model
    ) {
        String activeUser = UiSessionAdvice.resolveActiveUsername(session);
        List<RequisitionResponse> requisitions = mine
                ? requisitionService.listMyRequisitions(activeUser)
                : requisitionService.listAll();

        if (status != null) {
            requisitions = requisitions.stream()
                    .filter(r -> r.status() == status)
                    .toList();
        }
        if (q != null && !q.isBlank()) {
            String term = q.trim().toLowerCase(Locale.ROOT);
            requisitions = requisitions.stream()
                    .filter(r -> r.requisitionNumber().toLowerCase(Locale.ROOT).contains(term)
                            || r.title().toLowerCase(Locale.ROOT).contains(term)
                            || r.departmentName().toLowerCase(Locale.ROOT).contains(term))
                    .toList();
        }

        model.addAttribute("requisitions", requisitions);
        model.addAttribute("statuses", RequisitionStatus.values());
        model.addAttribute("selectedStatus", status);
        model.addAttribute("searchQuery", q);
        model.addAttribute("mineOnly", mine);
        return "requisitions/list";
    }

    @GetMapping("/new")
    @PreAuthorize("hasAnyRole('ADMIN', 'REQUESTER', 'APPROVER', 'PROCUREMENT_MANAGER')")
    public String showCreateForm(Model model) {
        populateFormOptions(model);
        model.addAttribute("requisition", null);
        return "requisitions/form";
    }

    @GetMapping("/{id}/edit")
    @PreAuthorize("hasAnyRole('ADMIN', 'REQUESTER', 'APPROVER', 'PROCUREMENT_MANAGER')")
    public String showEditForm(
            @PathVariable Long id,
            Model model,
            RedirectAttributes redirectAttributes
    ) {
        try {
            RequisitionResponse req = requisitionService.getRequisition(id);
            if (req.status() != RequisitionStatus.DRAFT
                    && req.status() != RequisitionStatus.RETURNED_FOR_CHANGES) {
                redirectAttributes.addFlashAttribute("errorMessage",
                        "Requisition in status " + req.status() + " cannot be edited.");
                return "redirect:/ui/requisitions/" + id;
            }
            populateFormOptions(model);
            model.addAttribute("requisition", req);
            return "requisitions/form";
        } catch (ResourceNotFoundException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/ui/requisitions";
        }
    }

    @GetMapping("/{id}")
    public String viewRequisitionDetail(
            @PathVariable Long id,
            HttpSession session,
            Model model,
            RedirectAttributes redirectAttributes
    ) {
        try {
            RequisitionResponse req = requisitionService.getRequisition(id);
            String activeUser = UiSessionAdvice.resolveActiveUsername(session);
            WorkflowInboxItemResponse actionableStep = workflowAutomationService.getPendingInbox(activeUser)
                    .stream()
                    .filter(item -> item.requisitionId().equals(id))
                    .findFirst()
                    .orElse(null);

            model.addAttribute("requisition", req);
            model.addAttribute("actionableStep", actionableStep);
            return "requisitions/detail";
        } catch (ResourceNotFoundException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/ui/requisitions";
        }
    }

    private void populateFormOptions(Model model) {
        List<DepartmentResponse> activeDepts = masterDataService.listDepartments().stream()
                .filter(DepartmentResponse::active)
                .toList();
        List<CategoryResponse> activeCategories = masterDataService.listCategories().stream()
                .filter(CategoryResponse::active)
                .toList();
        List<SupplierResponse> activeSuppliers = supplierService.listSuppliers(SupplierStatus.ACTIVE);

        model.addAttribute("departments", activeDepts);
        model.addAttribute("categories", activeCategories);
        model.addAttribute("suppliers", activeSuppliers);
    }
}
