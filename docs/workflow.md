# Procurement Workflow Architecture

## 1. Purchase Requisition State Machine (Implemented)
Centralized in `RequisitionStateMachine.java` (`EnumMap`-backed transition tables for `PurchaseRequisition` and `ApprovalStep`).

```mermaid
stateDiagram-v2
    [*] --> DRAFT : Create draft (RequisitionService)
    DRAFT --> SUBMITTED : SUBMIT
    DRAFT --> CANCELLED : CANCEL

    RETURNED_FOR_CHANGES --> SUBMITTED : SUBMIT (resubmission)
    RETURNED_FOR_CHANGES --> CANCELLED : CANCEL

    SUBMITTED --> PENDING_APPROVAL : ROUTE_TO_APPROVAL (WorkflowAutomationService)
    SUBMITTED --> CANCELLED : CANCEL

    PENDING_APPROVAL --> PENDING_APPROVAL : ADVANCE_LEVEL / REASSIGN
    PENDING_APPROVAL --> APPROVED : COMPLETE_APPROVAL (final level)
    PENDING_APPROVAL --> REJECTED : REJECT
    PENDING_APPROVAL --> RETURNED_FOR_CHANGES : RETURN_FOR_CHANGES
    PENDING_APPROVAL --> ESCALATED : ESCALATE / SLA timeout
    PENDING_APPROVAL --> CANCELLED : CANCEL

    ESCALATED --> PENDING_APPROVAL : ADVANCE_LEVEL / REASSIGN
    ESCALATED --> APPROVED : COMPLETE_APPROVAL
    ESCALATED --> REJECTED : REJECT
    ESCALATED --> RETURNED_FOR_CHANGES : RETURN_FOR_CHANGES
    ESCALATED --> ESCALATED : ESCALATE
    ESCALATED --> CANCELLED : CANCEL

    APPROVED --> CONVERTED_TO_PO : CONVERT_TO_PO (Milestone 3)
    REJECTED --> [*]
    CANCELLED --> [*]
    CONVERTED_TO_PO --> [*]
```

---

## 2. Approval Step State Machine (Implemented)
Each `ApprovalStep` transitions through its own `EnumMap` table in `RequisitionStateMachine.java`:

```mermaid
stateDiagram-v2
    [*] --> PENDING : Generated on requisition submit
    PENDING --> APPROVED : APPROVE
    PENDING --> REJECTED : REJECT
    PENDING --> RETURNED : RETURN
    PENDING --> ESCALATED : ESCALATE / timeout with escalation role
    PENDING --> TIMED_OUT : TIMEOUT (no higher escalation role)
    PENDING --> REASSIGNED : REASSIGN (delegatedFrom recorded)
    PENDING --> SKIPPED : SKIP (earlier rejection, return, or cancel)

    REASSIGNED --> APPROVED : APPROVE
    REASSIGNED --> REJECTED : REJECT
    REASSIGNED --> RETURNED : RETURN
    REASSIGNED --> ESCALATED : ESCALATE / timeout with escalation role
    REASSIGNED --> TIMED_OUT : TIMEOUT
    REASSIGNED --> REASSIGNED : REASSIGN
    REASSIGNED --> SKIPPED : SKIP

    ESCALATED --> APPROVED : APPROVE
    ESCALATED --> REJECTED : REJECT
    ESCALATED --> RETURNED : RETURN
    ESCALATED --> REASSIGNED : REASSIGN
    ESCALATED --> SKIPPED : SKIP

    TIMED_OUT --> APPROVED : APPROVE
    TIMED_OUT --> REJECTED : REJECT
    TIMED_OUT --> RETURNED : RETURN
    TIMED_OUT --> REASSIGNED : REASSIGN
    TIMED_OUT --> SKIPPED : SKIP

    APPROVED --> [*]
    REJECTED --> [*]
    RETURNED --> [*]
    SKIPPED --> [*]
```

---

## 3. Multi-Level Approval Routing & Exception Flow (Implemented)

```mermaid
flowchart LR
    A["Submit Requisition"] --> B["RequisitionService: validate dept, category, active suppliers, budget"]
    B --> C["ApprovalChainResolver: match active rules by dept, category, totalAmount"]
    C --> D{"Missing or Conflicting Rules?"}
    D -- "Yes" --> E["Throw BusinessRuleException (422)"]
    D -- "No" --> F["Select highest-specificity rule per level_order (+2 dept, +1 cat)"]
    F --> G["Generate ApprovalSteps; activate Level 1 with due_at = now + sla_hours"]
    G --> H{"Active Step Action"}
    H -- "Approve" --> I{"Next PENDING level?"}
    I -- "Yes" --> J["Assign next approver + SLA due_at; stay PENDING_APPROVAL"]
    I -- "No" --> K["Mark Requisition APPROVED + approved_at"]
    H -- "Reject" --> L["Mark step REJECTED, skip remaining, mark Requisition REJECTED"]
    H -- "Return for Changes" --> M["Mark step RETURNED, skip remaining, mark RETURNED_FOR_CHANGES"]
    H -- "Reassign / Delegate" --> N["Set delegated_from, update assigned_approver, mark step REASSIGNED"]
    H -- "Scheduled SLA Timeout / Escalate" --> O["Route to escalation_role, clear due_at to prevent duplicate loops, mark ESCALATED / TIMED_OUT"]
```

---

## 4. Purchase Order Lifecycle State Machine (Implemented)
Centralized in `PurchaseOrderStateMachine.java` (`EnumMap`-backed transition table over `POStatus` and `POTrigger`) and orchestrated by `PurchaseOrderService.java` and `GoodsReceiptService.java`.

- **PO Generation:** Only `APPROVED` requisitions with at least one line item can generate a `DRAFT` PO (transitioning the requisition via `CONVERT_TO_PO` to `CONVERTED_TO_PO`; duplicate PO generation per requisition is blocked).
- **Commercial Edits:** Supplier, payment terms, shipping address, and expected delivery date may only be edited while in `DRAFT`.
- **Supplier Enforcement:** Issuing a PO validates that the assigned supplier is `ACTIVE`.
- **Cancellation Rules:** Permitted from `DRAFT`, `ISSUED`, or `ACKNOWLEDGED` with a mandatory cancellation reason; disallowed once any goods receipt has moved the PO to `PARTIALLY_RECEIVED`, `RECEIVED`, or `CLOSED`.

```mermaid
stateDiagram-v2
    [*] --> DRAFT : Generated from APPROVED requisition (CONVERT_TO_PO)
    DRAFT --> ISSUED : ISSUE (ACTIVE supplier required)
    DRAFT --> CANCELLED : CANCEL (reason required)

    ISSUED --> ACKNOWLEDGED : ACKNOWLEDGE (supplier confirmation)
    ISSUED --> PARTIALLY_RECEIVED : RECEIVE_PARTIAL (partial GoodsReceipt)
    ISSUED --> RECEIVED : RECEIVE_COMPLETE (full GoodsReceipt)
    ISSUED --> CANCELLED : CANCEL (reason required)

    ACKNOWLEDGED --> PARTIALLY_RECEIVED : RECEIVE_PARTIAL (partial GoodsReceipt)
    ACKNOWLEDGED --> RECEIVED : RECEIVE_COMPLETE (full GoodsReceipt)
    ACKNOWLEDGED --> CANCELLED : CANCEL (reason required)

    PARTIALLY_RECEIVED --> PARTIALLY_RECEIVED : RECEIVE_PARTIAL (additional partial receipt)
    PARTIALLY_RECEIVED --> RECEIVED : RECEIVE_COMPLETE (all items fulfilled)

    RECEIVED --> CLOSED : CLOSE (explicit business close operation)
    CLOSED --> [*]
    CANCELLED --> [*]
```

---

## 5. Goods Receipt Processing & Automatic PO Updates (Implemented)
Implemented in `GoodsReceiptService.java` using transactional execution, pessimistic row locking (`PurchaseOrderRepository.findByIdForUpdate`), optional optimistic concurrency check (`expectedPoVersion`), cumulative `POItem` quantity tracking, and audit logging.

```mermaid
flowchart LR
    A["POST /api/v1/goods-receipts"] --> B["Lock PurchaseOrder FOR UPDATE + Check expectedPoVersion (409 on stale)"]
    B --> C{"PO Status is ISSUED, ACKNOWLEDGED, or PARTIALLY_RECEIVED?"}
    C -- "No (DRAFT / RECEIVED / CLOSED / CANCELLED)" --> D["Reject with BusinessRuleException (422)"]
    C -- "Yes" --> E["Validate Items: qtyReceived > 0, no duplicates, qtyAccepted + qtyRejected = qtyReceived"]
    E --> F{"qtyReceived <= remaining?"}
    F -- "No (Over-receive)" --> G["Reject & Roll Back Transaction (422)"]
    F -- "Yes" --> H["Increment POItem.quantityReceived; add GoodsReceiptItem"]
    H --> I{"Any rejected units?"}
    I -- "Yes" --> J["GoodsReceiptStatus = DISCREPANCY"]
    I -- "No" --> K{"All PO items received >= ordered?"}
    K -- "Yes" --> L["GoodsReceiptStatus = COMPLETE; Trigger PO RECEIVE_COMPLETE -> RECEIVED"]
    K -- "No" --> M["GoodsReceiptStatus = PARTIAL; Trigger PO RECEIVE_PARTIAL -> PARTIALLY_RECEIVED"]
    J --> N{"All PO items received >= ordered?"}
    N -- "Yes" --> O["Trigger PO RECEIVE_COMPLETE -> RECEIVED"]
    N -- "No" --> P["Trigger PO RECEIVE_PARTIAL -> PARTIALLY_RECEIVED"]
```
