package com.vidzai.procurement.controller.ui;

import com.vidzai.procurement.dto.ProcurementKpiSummaryResponse;
import com.vidzai.procurement.exception.BusinessRuleException;
import com.vidzai.procurement.service.ProcurementAnalyticsService;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
@PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT_MANAGER', 'AUDITOR')")
@RequestMapping("/ui/analytics")
public class AnalyticsUiController {

    private final ProcurementAnalyticsService analyticsService;

    public AnalyticsUiController(ProcurementAnalyticsService analyticsService) {
        this.analyticsService = analyticsService;
    }

    @GetMapping
    public String showDashboard(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            Model model
    ) {
        LocalDate effectiveStart = startDate;
        LocalDate effectiveEnd = endDate;

        ProcurementKpiSummaryResponse kpiSummary;
        try {
            kpiSummary = analyticsService.getKpiSummary(effectiveStart, effectiveEnd);
        } catch (BusinessRuleException ex) {
            model.addAttribute("errorMessage", ex.getMessage());
            effectiveStart = null;
            effectiveEnd = null;
            kpiSummary = analyticsService.getKpiSummary(null, null);
        }

        model.addAttribute("startDate", effectiveStart);
        model.addAttribute("endDate", effectiveEnd);
        model.addAttribute("kpiSummary", kpiSummary);
        model.addAttribute("departmentSpend", analyticsService.getSpendByDepartment(effectiveStart, effectiveEnd));
        model.addAttribute("categorySpend", analyticsService.getSpendByCategory(effectiveStart, effectiveEnd));
        model.addAttribute("supplierSpend", analyticsService.getSpendBySupplier(effectiveStart, effectiveEnd));
        model.addAttribute("monthlyTrends", analyticsService.getMonthlySpendTrends(effectiveStart, effectiveEnd));
        model.addAttribute("supplierPerformance",
                analyticsService.getSupplierPerformance(effectiveStart, effectiveEnd, null));
        model.addAttribute("orderReceiptStats",
                analyticsService.getOrderAndReceiptStats(effectiveStart, effectiveEnd));
        return "analytics/dashboard";
    }
}
