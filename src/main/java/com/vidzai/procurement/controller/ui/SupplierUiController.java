package com.vidzai.procurement.controller.ui;

import com.vidzai.procurement.dto.SupplierResponse;
import com.vidzai.procurement.entity.enums.SupplierStatus;
import com.vidzai.procurement.exception.ResourceNotFoundException;
import com.vidzai.procurement.service.SupplierService;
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
@RequestMapping("/ui/suppliers")
public class SupplierUiController {

    private final SupplierService supplierService;

    public SupplierUiController(SupplierService supplierService) {
        this.supplierService = supplierService;
    }

    @GetMapping
    public String listSuppliers(
            @RequestParam(required = false) SupplierStatus status,
            @RequestParam(required = false) String q,
            Model model
    ) {
        List<SupplierResponse> suppliers = supplierService.listSuppliers(status);
        if (q != null && !q.isBlank()) {
            String term = q.trim().toLowerCase(Locale.ROOT);
            suppliers = suppliers.stream()
                    .filter(s -> s.name().toLowerCase(Locale.ROOT).contains(term)
                            || s.supplierCode().toLowerCase(Locale.ROOT).contains(term)
                            || s.taxId().toLowerCase(Locale.ROOT).contains(term))
                    .toList();
        }

        model.addAttribute("suppliers", suppliers);
        model.addAttribute("statuses", SupplierStatus.values());
        model.addAttribute("selectedStatus", status);
        model.addAttribute("searchQuery", q);
        return "suppliers/list";
    }

    @GetMapping("/new")
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPPLIER_MANAGER')")
    public String showRegistrationForm() {
        return "suppliers/form";
    }

    @GetMapping("/{id}")
    public String viewSupplierDetail(
            @PathVariable Long id,
            Model model,
            RedirectAttributes redirectAttributes
    ) {
        try {
            SupplierResponse supplier = supplierService.getSupplier(id);
            model.addAttribute("supplier", supplier);
            return "suppliers/detail";
        } catch (ResourceNotFoundException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/ui/suppliers";
        }
    }
}
