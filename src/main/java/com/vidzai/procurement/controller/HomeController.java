package com.vidzai.procurement.controller;

import com.vidzai.procurement.controller.ui.UiSessionAdvice;
import com.vidzai.procurement.dto.DepartmentResponse;
import com.vidzai.procurement.dto.RequisitionResponse;
import com.vidzai.procurement.dto.SupplierResponse;
import com.vidzai.procurement.entity.enums.RequisitionStatus;
import com.vidzai.procurement.entity.enums.SupplierStatus;
import com.vidzai.procurement.service.MasterDataService;
import com.vidzai.procurement.service.RequisitionService;
import com.vidzai.procurement.service.SupplierService;
import com.vidzai.procurement.service.SystemHealthService;
import jakarta.servlet.http.HttpSession;
import java.util.List;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class HomeController {

    private final SystemHealthService systemHealthService;
    private final SupplierService supplierService;
    private final MasterDataService masterDataService;
    private final RequisitionService requisitionService;

    public HomeController(
            SystemHealthService systemHealthService,
            SupplierService supplierService,
            MasterDataService masterDataService,
            RequisitionService requisitionService
    ) {
        this.systemHealthService = systemHealthService;
        this.supplierService = supplierService;
        this.masterDataService = masterDataService;
        this.requisitionService = requisitionService;
    }

    @GetMapping("/")
    public String home(Model model, HttpSession session) {
        List<SupplierResponse> suppliers = supplierService.listSuppliers(null);
        List<DepartmentResponse> departments = masterDataService.listDepartments();
        List<RequisitionResponse> allRequisitions = requisitionService.listAll();
        String activeUser = UiSessionAdvice.resolveActiveUsername(session);
        List<RequisitionResponse> myRequisitions = requisitionService.listMyRequisitions(activeUser);

        long activeSuppliers = suppliers.stream()
                .filter(s -> s.status() == SupplierStatus.ACTIVE)
                .count();
        long pendingValidationSuppliers = suppliers.stream()
                .filter(s -> s.status() == SupplierStatus.PENDING_VALIDATION)
                .count();
        long inFlightRequisitions = allRequisitions.stream()
                .filter(r -> r.status() == RequisitionStatus.PENDING_APPROVAL || r.status() == RequisitionStatus.ESCALATED)
                .count();
        long approvedRequisitions = allRequisitions.stream()
                .filter(r -> r.status() == RequisitionStatus.APPROVED)
                .count();

        model.addAttribute("health", systemHealthService.getHealthStatus());
        model.addAttribute("totalSuppliers", suppliers.size());
        model.addAttribute("activeSuppliers", activeSuppliers);
        model.addAttribute("pendingValidationSuppliers", pendingValidationSuppliers);
        model.addAttribute("totalRequisitions", allRequisitions.size());
        model.addAttribute("inFlightRequisitions", inFlightRequisitions);
        model.addAttribute("approvedRequisitions", approvedRequisitions);
        model.addAttribute("myRequisitionCount", myRequisitions.size());
        model.addAttribute("departments", departments);
        model.addAttribute("recentRequisitions", allRequisitions.stream().limit(5).toList());
        return "index";
    }
}
