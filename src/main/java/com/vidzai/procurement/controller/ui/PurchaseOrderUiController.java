package com.vidzai.procurement.controller.ui;

import com.vidzai.procurement.dto.AuditLogResponse;
import com.vidzai.procurement.dto.GoodsReceiptResponse;
import com.vidzai.procurement.dto.POReceiptSummaryResponse;
import com.vidzai.procurement.dto.PurchaseOrderResponse;
import com.vidzai.procurement.dto.RequisitionResponse;
import com.vidzai.procurement.dto.SupplierResponse;
import com.vidzai.procurement.entity.enums.POStatus;
import com.vidzai.procurement.entity.enums.RequisitionStatus;
import com.vidzai.procurement.entity.enums.SupplierStatus;
import com.vidzai.procurement.exception.ResourceNotFoundException;
import com.vidzai.procurement.service.GoodsReceiptService;
import com.vidzai.procurement.service.PurchaseOrderService;
import com.vidzai.procurement.service.RequisitionService;
import com.vidzai.procurement.service.SupplierService;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class PurchaseOrderUiController {

    private final PurchaseOrderService purchaseOrderService;
    private final GoodsReceiptService goodsReceiptService;
    private final RequisitionService requisitionService;
    private final SupplierService supplierService;

    public PurchaseOrderUiController(
            PurchaseOrderService purchaseOrderService,
            GoodsReceiptService goodsReceiptService,
            RequisitionService requisitionService,
            SupplierService supplierService
    ) {
        this.purchaseOrderService = purchaseOrderService;
        this.goodsReceiptService = goodsReceiptService;
        this.requisitionService = requisitionService;
        this.supplierService = supplierService;
    }

    @GetMapping("/ui/purchase-orders")
    public String listPurchaseOrders(
            @RequestParam(required = false) POStatus status,
            @RequestParam(required = false) String q,
            Model model
    ) {
        List<PurchaseOrderResponse> purchaseOrders = purchaseOrderService.listPurchaseOrders(status, null, null);
        if (q != null && !q.isBlank()) {
            String term = q.trim().toLowerCase(Locale.ROOT);
            purchaseOrders = purchaseOrders.stream()
                    .filter(po -> po.poNumber().toLowerCase(Locale.ROOT).contains(term)
                            || po.supplierName().toLowerCase(Locale.ROOT).contains(term)
                            || (po.requisitionNumber() != null
                                    && po.requisitionNumber().toLowerCase(Locale.ROOT).contains(term))
                            || po.departmentName().toLowerCase(Locale.ROOT).contains(term))
                    .toList();
        }

        List<RequisitionResponse> approvedRequisitions = requisitionService.listAll().stream()
                .filter(req -> req.status() == RequisitionStatus.APPROVED)
                .toList();
        List<SupplierResponse> activeSuppliers = supplierService.listSuppliers(SupplierStatus.ACTIVE);

        model.addAttribute("purchaseOrders", purchaseOrders);
        model.addAttribute("statuses", POStatus.values());
        model.addAttribute("selectedStatus", status);
        model.addAttribute("searchQuery", q);
        model.addAttribute("approvedRequisitions", approvedRequisitions);
        model.addAttribute("activeSuppliers", activeSuppliers);
        return "purchase-orders/list";
    }

    @GetMapping("/ui/purchase-orders/{id}")
    public String viewPurchaseOrderDetail(
            @PathVariable Long id,
            Model model,
            RedirectAttributes redirectAttributes
    ) {
        try {
            PurchaseOrderResponse po = purchaseOrderService.getPurchaseOrder(id);
            POReceiptSummaryResponse receiptSummary = goodsReceiptService.getPurchaseOrderReceiptSummary(id);
            List<AuditLogResponse> auditHistory = purchaseOrderService.getHistory(id);
            List<SupplierResponse> activeSuppliers = supplierService.listSuppliers(SupplierStatus.ACTIVE);

            boolean canReceive = po.status() == POStatus.ISSUED
                    || po.status() == POStatus.ACKNOWLEDGED
                    || po.status() == POStatus.PARTIALLY_RECEIVED;

            model.addAttribute("po", po);
            model.addAttribute("receiptSummary", receiptSummary);
            model.addAttribute("auditHistory", auditHistory);
            model.addAttribute("activeSuppliers", activeSuppliers);
            model.addAttribute("canReceive", canReceive);
            return "purchase-orders/detail";
        } catch (ResourceNotFoundException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/ui/purchase-orders";
        }
    }

    @GetMapping("/ui/goods-receipts")
    public String showGoodsReceiptsWorkspace(
            @RequestParam(required = false) Long purchaseOrderId,
            @RequestParam(required = false) Long receiptId,
            Model model,
            RedirectAttributes redirectAttributes
    ) {
        List<PurchaseOrderResponse> eligiblePos = purchaseOrderService.listPurchaseOrders(null, null, null).stream()
                .filter(po -> po.status() == POStatus.ISSUED
                        || po.status() == POStatus.ACKNOWLEDGED
                        || po.status() == POStatus.PARTIALLY_RECEIVED)
                .toList();

        Long selectedPoId = purchaseOrderId;
        if (selectedPoId == null && !eligiblePos.isEmpty()) {
            selectedPoId = eligiblePos.get(0).id();
        }

        POReceiptSummaryResponse selectedSummary = null;
        if (selectedPoId != null) {
            try {
                selectedSummary = goodsReceiptService.getPurchaseOrderReceiptSummary(selectedPoId);
            } catch (ResourceNotFoundException ex) {
                redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
                return "redirect:/ui/goods-receipts";
            }
        }

        GoodsReceiptResponse selectedReceipt = null;
        if (receiptId != null) {
            try {
                selectedReceipt = goodsReceiptService.getGoodsReceipt(receiptId);
            } catch (ResourceNotFoundException ex) {
                redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
                return "redirect:/ui/goods-receipts";
            }
        }

        List<GoodsReceiptResponse> allReceipts = goodsReceiptService.listGoodsReceipts(null, null);

        model.addAttribute("eligiblePos", eligiblePos);
        model.addAttribute("selectedPoId", selectedPoId);
        model.addAttribute("selectedSummary", selectedSummary);
        model.addAttribute("allReceipts", allReceipts);
        model.addAttribute("selectedReceipt", selectedReceipt);
        return "purchase-orders/receipts";
    }
}
