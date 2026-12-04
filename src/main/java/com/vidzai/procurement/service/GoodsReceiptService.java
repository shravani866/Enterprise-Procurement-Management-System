package com.vidzai.procurement.service;

import com.vidzai.procurement.dto.GoodsReceiptCreateRequest;
import com.vidzai.procurement.dto.GoodsReceiptItemRequest;
import com.vidzai.procurement.dto.GoodsReceiptResponse;
import com.vidzai.procurement.dto.POReceiptSummaryResponse;
import com.vidzai.procurement.entity.GoodsReceipt;
import com.vidzai.procurement.entity.GoodsReceiptItem;
import com.vidzai.procurement.entity.POItem;
import com.vidzai.procurement.entity.PurchaseOrder;
import com.vidzai.procurement.entity.User;
import com.vidzai.procurement.entity.enums.AuditAction;
import com.vidzai.procurement.entity.enums.GoodsReceiptStatus;
import com.vidzai.procurement.entity.enums.POStatus;
import com.vidzai.procurement.exception.BusinessRuleException;
import com.vidzai.procurement.exception.ResourceNotFoundException;
import com.vidzai.procurement.mapper.GoodsReceiptMapper;
import com.vidzai.procurement.repository.GoodsReceiptRepository;
import com.vidzai.procurement.repository.PurchaseOrderRepository;
import com.vidzai.procurement.service.workflow.PurchaseOrderStateMachine;
import com.vidzai.procurement.service.workflow.PurchaseOrderStateMachine.POTrigger;
import jakarta.persistence.OptimisticLockException;
import java.time.Instant;
import java.time.Year;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages goods receipt registration against purchase orders, cumulative PO item
 * quantity tracking, concurrency-safe over-receiving protection, automatic PO lifecycle
 * updates, and audit logging.
 */
@Service
public class GoodsReceiptService {

    private final GoodsReceiptRepository goodsReceiptRepository;
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final PurchaseOrderStateMachine poStateMachine;
    private final GoodsReceiptMapper goodsReceiptMapper;
    private final AuditLogService auditLogService;
    private final CurrentUserService currentUserService;

    public GoodsReceiptService(
            GoodsReceiptRepository goodsReceiptRepository,
            PurchaseOrderRepository purchaseOrderRepository,
            PurchaseOrderStateMachine poStateMachine,
            GoodsReceiptMapper goodsReceiptMapper,
            AuditLogService auditLogService,
            CurrentUserService currentUserService
    ) {
        this.goodsReceiptRepository = goodsReceiptRepository;
        this.purchaseOrderRepository = purchaseOrderRepository;
        this.poStateMachine = poStateMachine;
        this.goodsReceiptMapper = goodsReceiptMapper;
        this.auditLogService = auditLogService;
        this.currentUserService = currentUserService;
    }

    /**
     * Records a goods receipt against an issued, acknowledged, or partially received
     * purchase order using pessimistic row locking and optional optimistic version verification.
     *
     * @param request       goods receipt creation payload
     * @param actorUsername optional acting username
     * @return created {@link GoodsReceiptResponse}
     */
    @Transactional
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT_MANAGER')")
    public GoodsReceiptResponse recordGoodsReceipt(GoodsReceiptCreateRequest request, String actorUsername) {
        PurchaseOrder po = purchaseOrderRepository.findByIdForUpdate(request.purchaseOrderId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Purchase order not found with id: " + request.purchaseOrderId()));

        if (request.expectedPoVersion() != null && !request.expectedPoVersion().equals(po.getVersion())) {
            throw new OptimisticLockException(
                    "Purchase order " + po.getPoNumber() + " was modified concurrently. Expected version "
                            + request.expectedPoVersion() + " but found " + po.getVersion());
        }

        validatePoReceivable(po);

        if (request.items() == null || request.items().isEmpty()) {
            throw new BusinessRuleException("At least one goods receipt line item is required");
        }

        Map<Long, POItem> poItemsById = po.getItems().stream()
                .collect(Collectors.toMap(POItem::getId, Function.identity()));

        User receiver = currentUserService.resolveActor(actorUsername, "proc.manager");

        GoodsReceipt receipt = new GoodsReceipt();
        receipt.setReceiptNumber(generateReceiptNumber());
        receipt.setPurchaseOrder(po);
        receipt.setReceivedBy(receiver);
        receipt.setReceivedAt(request.receivedAt() != null ? request.receivedAt() : Instant.now());
        receipt.setDeliveryNoteRef(trimToNull(request.deliveryNoteRef()));
        receipt.setInspectionNotes(trimToNull(request.inspectionNotes()));

        Set<Long> seenPoItemIds = new HashSet<>();
        Map<Long, Integer> priorReceivedByPoItemId = new HashMap<>();
        boolean hasRejectedItems = false;
        int totalUnitsReceivedNow = 0;

        for (GoodsReceiptItemRequest itemReq : request.items()) {
            if (itemReq.poItemId() == null) {
                throw new BusinessRuleException("PO item ID is required for every receipt line");
            }
            if (!seenPoItemIds.add(itemReq.poItemId())) {
                throw new BusinessRuleException("Duplicate PO item ID in goods receipt: " + itemReq.poItemId());
            }

            POItem poItem = poItemsById.get(itemReq.poItemId());
            if (poItem == null) {
                throw new BusinessRuleException(
                        "PO item " + itemReq.poItemId() + " does not belong to purchase order " + po.getPoNumber());
            }

            Integer qtyReceived = itemReq.quantityReceived();
            if (qtyReceived == null || qtyReceived <= 0) {
                throw new BusinessRuleException(
                        "Received quantity must be greater than zero for item '" + poItem.getItemName() + "'");
            }

            AcceptedRejectedQuantities split = resolveAcceptedRejected(
                    qtyReceived, itemReq.quantityAccepted(), itemReq.quantityRejected(), poItem.getItemName());
            if (split.rejected() > 0) {
                hasRejectedItems = true;
            }

            int previouslyReceived = poItem.getQuantityReceived();
            int remaining = poItem.getQuantityOrdered() - previouslyReceived;
            if (qtyReceived > remaining) {
                throw new BusinessRuleException(
                        "Cannot receive " + qtyReceived + " units for '" + poItem.getItemName()
                                + "': ordered=" + poItem.getQuantityOrdered()
                                + ", previouslyReceived=" + previouslyReceived
                                + ", remaining=" + remaining);
            }

            priorReceivedByPoItemId.put(poItem.getId(), previouslyReceived);
            poItem.setQuantityReceived(previouslyReceived + qtyReceived);
            totalUnitsReceivedNow += qtyReceived;

            GoodsReceiptItem grItem = new GoodsReceiptItem();
            grItem.setGoodsReceipt(receipt);
            grItem.setPoItem(poItem);
            grItem.setQuantityReceived(qtyReceived);
            grItem.setQuantityAccepted(split.accepted());
            grItem.setQuantityRejected(split.rejected());
            grItem.setRemarks(trimToNull(itemReq.remarks()));
            receipt.getItems().add(grItem);
        }

        boolean allItemsFullyReceived = po.getItems().stream()
                .allMatch(item -> item.getQuantityReceived() >= item.getQuantityOrdered());

        POStatus previousPoStatus = po.getStatus();
        POTrigger trigger = allItemsFullyReceived ? POTrigger.RECEIVE_COMPLETE : POTrigger.RECEIVE_PARTIAL;
        POStatus nextPoStatus = poStateMachine.transition(po, trigger);
        po.setUpdatedAt(Instant.now());

        if (hasRejectedItems) {
            receipt.setStatus(GoodsReceiptStatus.DISCREPANCY);
        } else if (allItemsFullyReceived) {
            receipt.setStatus(GoodsReceiptStatus.COMPLETE);
        } else {
            receipt.setStatus(GoodsReceiptStatus.PARTIAL);
        }

        purchaseOrderRepository.save(po);
        GoodsReceipt savedReceipt = goodsReceiptRepository.save(receipt);

        auditLogService.record(
                "GOODS_RECEIPT",
                savedReceipt.getId(),
                AuditAction.RECEIVE_GOODS,
                receiver,
                "Recorded " + savedReceipt.getReceiptNumber() + " for PO " + po.getPoNumber()
                        + " (" + savedReceipt.getStatus() + ", units=" + totalUnitsReceivedNow + ")"
        );
        auditLogService.record(
                "PURCHASE_ORDER",
                po.getId(),
                AuditAction.RECEIVE_GOODS,
                receiver,
                "Received " + totalUnitsReceivedNow + " unit(s) via " + savedReceipt.getReceiptNumber()
                        + "; PO status=" + nextPoStatus
        );
        if (previousPoStatus != nextPoStatus) {
            auditLogService.record(
                    "PURCHASE_ORDER",
                    po.getId(),
                    AuditAction.STATUS_CHANGE,
                    receiver,
                    "PO " + po.getPoNumber() + " transitioned " + previousPoStatus + " -> " + nextPoStatus
            );
        }

        return goodsReceiptMapper.toResponse(savedReceipt, priorReceivedByPoItemId);
    }

    /**
     * Lists goods receipts optionally filtered by purchase order ID and receipt status.
     *
     * @param purchaseOrderId optional purchase order ID filter
     * @param status          optional {@link GoodsReceiptStatus} filter
     * @return ordered list of {@link GoodsReceiptResponse}
     */
    @Transactional(readOnly = true)
    public List<GoodsReceiptResponse> listGoodsReceipts(Long purchaseOrderId, GoodsReceiptStatus status) {
        List<GoodsReceipt> receipts;
        if (purchaseOrderId != null) {
            ensurePoExists(purchaseOrderId);
            receipts = goodsReceiptRepository.findByPurchaseOrderIdOrderByReceivedAtDescIdDesc(purchaseOrderId);
        } else {
            receipts = goodsReceiptRepository.findAllByOrderByReceivedAtDescIdDesc();
        }

        List<GoodsReceipt> filtered = receipts.stream()
                .filter(gr -> status == null || gr.getStatus() == status)
                .toList();

        Map<Long, Map<Long, Integer>> priorMapsByReceiptId = buildPriorReceivedCache(filtered);
        return filtered.stream()
                .map(gr -> goodsReceiptMapper.toResponse(gr, priorMapsByReceiptId.getOrDefault(gr.getId(), Map.of())))
                .toList();
    }

    /**
     * Retrieves a single goods receipt by its primary key.
     *
     * @param id goods receipt ID
     * @return {@link GoodsReceiptResponse}
     */
    @Transactional(readOnly = true)
    public GoodsReceiptResponse getGoodsReceipt(Long id) {
        GoodsReceipt receipt = goodsReceiptRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Goods receipt not found with id: " + id));
        Map<Long, Map<Long, Integer>> priorByReceiptId =
                buildPriorReceivedForPo(receipt.getPurchaseOrder().getId());
        return goodsReceiptMapper.toResponse(
                receipt, priorByReceiptId.getOrDefault(receipt.getId(), Map.of()));
    }

    /**
     * Lists all goods receipts recorded against a given purchase order.
     *
     * @param purchaseOrderId purchase order primary key
     * @return list of {@link GoodsReceiptResponse} ordered newest first
     */
    @Transactional(readOnly = true)
    public List<GoodsReceiptResponse> listReceiptsForPurchaseOrder(Long purchaseOrderId) {
        ensurePoExists(purchaseOrderId);
        Map<Long, Map<Long, Integer>> priorByReceiptId = buildPriorReceivedForPo(purchaseOrderId);
        return goodsReceiptRepository.findByPurchaseOrderIdOrderByReceivedAtDescIdDesc(purchaseOrderId).stream()
                .map(gr -> goodsReceiptMapper.toResponse(gr, priorByReceiptId.getOrDefault(gr.getId(), Map.of())))
                .toList();
    }

    /**
     * Returns item-level received vs outstanding quantities and values along with receipt
     * history for a purchase order.
     *
     * @param purchaseOrderId purchase order primary key
     * @return {@link POReceiptSummaryResponse}
     */
    @Transactional(readOnly = true)
    public POReceiptSummaryResponse getPurchaseOrderReceiptSummary(Long purchaseOrderId) {
        PurchaseOrder po = ensurePoExists(purchaseOrderId);
        Map<Long, Map<Long, Integer>> priorByReceiptId = buildPriorReceivedForPo(purchaseOrderId);
        List<GoodsReceiptResponse> receiptResponses = goodsReceiptRepository
                .findByPurchaseOrderIdOrderByReceivedAtDescIdDesc(purchaseOrderId).stream()
                .map(gr -> goodsReceiptMapper.toResponse(gr, priorByReceiptId.getOrDefault(gr.getId(), Map.of())))
                .toList();
        return goodsReceiptMapper.toPoSummaryResponse(po, receiptResponses);
    }

    private void validatePoReceivable(PurchaseOrder po) {
        POStatus status = po.getStatus();
        if (!poStateMachine.canTransition(status, POTrigger.RECEIVE_PARTIAL)
                && !poStateMachine.canTransition(status, POTrigger.RECEIVE_COMPLETE)) {
            throw new BusinessRuleException(
                    "Goods receipt cannot be recorded against purchase order " + po.getPoNumber()
                            + " in status " + status
                            + ". Purchase order must be ISSUED, ACKNOWLEDGED, or PARTIALLY_RECEIVED.");
        }
    }

    private AcceptedRejectedQuantities resolveAcceptedRejected(
            int received,
            Integer requestedAccepted,
            Integer requestedRejected,
            String itemName
    ) {
        int accepted;
        int rejected;
        if (requestedAccepted == null && requestedRejected == null) {
            accepted = received;
            rejected = 0;
        } else if (requestedAccepted == null) {
            rejected = requestedRejected;
            accepted = received - rejected;
        } else if (requestedRejected == null) {
            accepted = requestedAccepted;
            rejected = received - accepted;
        } else {
            accepted = requestedAccepted;
            rejected = requestedRejected;
        }

        if (accepted < 0 || rejected < 0 || (accepted + rejected) != received) {
            throw new BusinessRuleException(
                    "Accepted (" + accepted + ") plus rejected (" + rejected
                            + ") must equal received quantity (" + received + ") for item '" + itemName + "'");
        }
        return new AcceptedRejectedQuantities(accepted, rejected);
    }

    private Map<Long, Map<Long, Integer>> buildPriorReceivedCache(List<GoodsReceipt> receipts) {
        Map<Long, Map<Long, Integer>> result = new HashMap<>();
        Set<Long> processedPoIds = new HashSet<>();
        for (GoodsReceipt receipt : receipts) {
            Long poId = receipt.getPurchaseOrder().getId();
            if (processedPoIds.add(poId)) {
                result.putAll(buildPriorReceivedForPo(poId));
            }
        }
        return result;
    }

    private Map<Long, Map<Long, Integer>> buildPriorReceivedForPo(Long poId) {
        List<GoodsReceipt> chronological = goodsReceiptRepository.findByPurchaseOrderIdOrderByReceivedAtAscIdAsc(poId);
        Map<Long, Integer> runningTotalsByPoItem = new HashMap<>();
        Map<Long, Map<Long, Integer>> priorByReceiptId = new HashMap<>();

        for (GoodsReceipt receipt : chronological) {
            Map<Long, Integer> priorForReceipt = new HashMap<>();
            for (GoodsReceiptItem item : receipt.getItems()) {
                Long poItemId = item.getPoItem().getId();
                int prior = runningTotalsByPoItem.getOrDefault(poItemId, 0);
                priorForReceipt.put(poItemId, prior);
                runningTotalsByPoItem.put(poItemId, prior + item.getQuantityReceived());
            }
            if (receipt.getId() != null) {
                priorByReceiptId.put(receipt.getId(), priorForReceipt);
            }
        }
        return priorByReceiptId;
    }

    private PurchaseOrder ensurePoExists(Long purchaseOrderId) {
        return purchaseOrderRepository.findById(purchaseOrderId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Purchase order not found with id: " + purchaseOrderId));
    }

    private String generateReceiptNumber() {
        String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        return "GRN-" + Year.now().getValue() + "-" + suffix;
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private record AcceptedRejectedQuantities(int accepted, int rejected) {
    }
}
