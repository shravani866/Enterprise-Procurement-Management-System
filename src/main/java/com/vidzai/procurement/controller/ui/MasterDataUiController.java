package com.vidzai.procurement.controller.ui;

import com.vidzai.procurement.dto.ApprovalRuleResponse;
import com.vidzai.procurement.dto.CategoryResponse;
import com.vidzai.procurement.dto.DepartmentResponse;
import com.vidzai.procurement.entity.enums.RoleName;
import com.vidzai.procurement.service.MasterDataService;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
@RequestMapping("/ui/master-data")
public class MasterDataUiController {

    private final MasterDataService masterDataService;

    public MasterDataUiController(MasterDataService masterDataService) {
        this.masterDataService = masterDataService;
    }

    @GetMapping
    public String viewMasterData(
            @RequestParam(defaultValue = "departments") String tab,
            @RequestParam(required = false) String q,
            Model model
    ) {
        List<DepartmentResponse> allDepartments = masterDataService.listDepartments();
        List<CategoryResponse> allCategories = masterDataService.listCategories();
        List<ApprovalRuleResponse> allRules = masterDataService.listApprovalRules();

        String term = (q != null && !q.isBlank()) ? q.trim().toLowerCase(Locale.ROOT) : null;

        List<DepartmentResponse> departments = term == null ? allDepartments : allDepartments.stream()
                .filter(d -> d.name().toLowerCase(Locale.ROOT).contains(term)
                        || d.code().toLowerCase(Locale.ROOT).contains(term)
                        || d.costCenter().toLowerCase(Locale.ROOT).contains(term))
                .toList();

        List<CategoryResponse> categories = term == null ? allCategories : allCategories.stream()
                .filter(c -> c.name().toLowerCase(Locale.ROOT).contains(term)
                        || c.code().toLowerCase(Locale.ROOT).contains(term))
                .toList();

        List<ApprovalRuleResponse> rules = term == null ? allRules : allRules.stream()
                .filter(r -> r.name().toLowerCase(Locale.ROOT).contains(term)
                        || r.departmentName().toLowerCase(Locale.ROOT).contains(term)
                        || r.categoryName().toLowerCase(Locale.ROOT).contains(term)
                        || r.approverRole().name().toLowerCase(Locale.ROOT).contains(term))
                .toList();

        model.addAttribute("departments", departments);
        model.addAttribute("categories", categories);
        model.addAttribute("allDepartments", allDepartments);
        model.addAttribute("allCategories", allCategories);
        model.addAttribute("approvalRules", rules);
        model.addAttribute("roles", RoleName.values());
        model.addAttribute("activeTab", tab);
        model.addAttribute("searchQuery", q);
        return "master-data/index";
    }
}
