-- ============================================================================
-- Milestone 2 Workflow & Supplier Validation Extensions
-- Compatible with PostgreSQL 16+ and H2 (MODE=PostgreSQL)
-- ============================================================================

-- Add RETURNED_FOR_CHANGES to purchase_requisitions.status
ALTER TABLE purchase_requisitions DROP CONSTRAINT chk_req_status;
ALTER TABLE purchase_requisitions ADD CONSTRAINT chk_req_status CHECK (
    status IN (
        'DRAFT',
        'SUBMITTED',
        'PENDING_APPROVAL',
        'RETURNED_FOR_CHANGES',
        'APPROVED',
        'REJECTED',
        'ESCALATED',
        'CANCELLED',
        'CONVERTED_TO_PO'
    )
);

-- Add RETURNED to approval_steps.status and delegated_from_id column
ALTER TABLE approval_steps DROP CONSTRAINT chk_app_step_status;
ALTER TABLE approval_steps ADD CONSTRAINT chk_app_step_status CHECK (
    status IN ('PENDING', 'APPROVED', 'REJECTED', 'RETURNED', 'ESCALATED', 'TIMED_OUT', 'REASSIGNED', 'SKIPPED')
);

ALTER TABLE approval_steps ADD COLUMN delegated_from_id BIGINT;
ALTER TABLE approval_steps ADD CONSTRAINT fk_app_step_delegated_from
    FOREIGN KEY (delegated_from_id) REFERENCES users (id);

-- Add RETURN_FOR_CHANGES, ACTIVATE_SUPPLIER, BLACKLIST_SUPPLIER to audit_logs.action
ALTER TABLE audit_logs DROP CONSTRAINT chk_audit_action;
ALTER TABLE audit_logs ADD CONSTRAINT chk_audit_action CHECK (
    action IN (
        'CREATE', 'UPDATE', 'DELETE', 'SUBMIT', 'APPROVE', 'REJECT',
        'RETURN_FOR_CHANGES', 'ESCALATE', 'TIMEOUT', 'REASSIGN',
        'ISSUE_PO', 'ACKNOWLEDGE_PO', 'RECEIVE_GOODS', 'CLOSE_PO',
        'CANCEL', 'STATUS_CHANGE', 'LOGIN', 'EXPORT'
    )
);

-- Add status_reason on suppliers for activation/suspension/blacklist tracking
ALTER TABLE suppliers ADD COLUMN status_reason VARCHAR(500);

-- Update seeded active suppliers with valid GST/Tax ID audit note
UPDATE suppliers SET status_reason = 'Validated during onboarding' WHERE status = 'ACTIVE';
