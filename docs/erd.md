# Entity-Relationship Diagram (ERD)

The following Mermaid ERD reflects the normalized schema implemented across Flyway migrations `V1__init_schema.sql`, `V2__seed_demo_data.sql`, and `V3__milestone2_workflow_extensions.sql` and mapped to the JPA entities under `com.vidzai.procurement.entity`.

```mermaid
erDiagram
    ROLES {
        bigint id PK
        varchar name UK
        varchar description
        timestamptz created_at
    }

    DEPARTMENTS {
        bigint id PK
        varchar code UK
        varchar name UK
        varchar cost_center
        numeric annual_budget
        boolean active
    }

    USERS {
        bigint id PK
        varchar username UK
        varchar email UK
        varchar password_hash
        varchar full_name
        bigint department_id FK
        boolean active
    }

    USER_ROLES {
        bigint user_id PK,FK
        bigint role_id PK,FK
    }

    PROCUREMENT_CATEGORIES {
        bigint id PK
        varchar code UK
        varchar name UK
        bigint parent_category_id FK
        boolean active
    }

    SUPPLIERS {
        bigint id PK
        varchar supplier_code UK
        varchar name
        varchar tax_id UK
        varchar status
        varchar status_reason
        numeric rating
        numeric on_time_delivery_rate
        boolean compliance_verified
    }

    SUPPLIER_COMPLIANCE_DOCS {
        bigint id PK
        bigint supplier_id FK
        varchar doc_type
        varchar doc_number
        date issued_at
        date expires_at
        boolean verified
        bigint verified_by_id FK
    }

    APPROVAL_RULES {
        bigint id PK
        varchar name
        bigint department_id FK
        bigint category_id FK
        numeric min_amount
        numeric max_amount
        int level_order
        varchar approver_role
        varchar escalation_role
        int sla_hours
        boolean active
    }

    PURCHASE_REQUISITIONS {
        bigint id PK
        varchar requisition_number UK
        varchar title
        bigint requester_id FK
        bigint department_id FK
        bigint category_id FK
        bigint preferred_supplier_id FK
        varchar status
        numeric total_amount
        varchar currency
        date needed_by_date
        timestamptz submitted_at
        timestamptz approved_at
        varchar rejection_reason
        bigint version
    }

    REQUISITION_ITEMS {
        bigint id PK
        bigint requisition_id FK
        int line_number
        varchar item_name
        int quantity
        varchar unit_of_measure
        numeric unit_price
        numeric line_total
        bigint suggested_supplier_id FK
    }

    APPROVAL_STEPS {
        bigint id PK
        bigint requisition_id FK
        bigint approval_rule_id FK
        int level_order
        varchar required_role
        bigint assigned_approver_id FK
        bigint delegated_from_id FK
        bigint acted_by_id FK
        varchar status
        text comments
        timestamptz due_at
        timestamptz acted_at
    }

    PURCHASE_ORDERS {
        bigint id PK
        varchar po_number UK
        bigint requisition_id FK,UK
        bigint supplier_id FK
        bigint department_id FK
        bigint buyer_id FK
        varchar status
        numeric total_amount
        bigint version
    }

    PO_ITEMS {
        bigint id PK
        bigint purchase_order_id FK
        bigint requisition_item_id FK
        int line_number
        varchar item_name
        int quantity_ordered
        int quantity_received
        numeric unit_price
        numeric line_total
    }

    GOODS_RECEIPTS {
        bigint id PK
        varchar receipt_number UK
        bigint purchase_order_id FK
        bigint received_by_id FK
        timestamptz received_at
        varchar status
    }

    GOODS_RECEIPT_ITEMS {
        bigint id PK
        bigint goods_receipt_id FK
        bigint po_item_id FK
        int quantity_received
        int quantity_accepted
        int quantity_rejected
    }

    AUDIT_LOGS {
        bigint id PK
        varchar entity_type
        bigint entity_id
        varchar action
        bigint actor_id FK
        varchar actor_username
        timestamptz created_at
    }

    DEPARTMENTS ||--o{ USERS : employs
    USERS ||--o{ USER_ROLES : has
    ROLES ||--o{ USER_ROLES : assigned_to
    PROCUREMENT_CATEGORIES ||--o{ PROCUREMENT_CATEGORIES : parent_of

    SUPPLIERS ||--o{ SUPPLIER_COMPLIANCE_DOCS : provides
    USERS ||--o{ SUPPLIER_COMPLIANCE_DOCS : verifies

    DEPARTMENTS ||--o{ APPROVAL_RULES : scopes
    PROCUREMENT_CATEGORIES ||--o{ APPROVAL_RULES : scopes

    USERS ||--o{ PURCHASE_REQUISITIONS : requests
    DEPARTMENTS ||--o{ PURCHASE_REQUISITIONS : owns
    PROCUREMENT_CATEGORIES ||--o{ PURCHASE_REQUISITIONS : classifies
    SUPPLIERS ||--o{ PURCHASE_REQUISITIONS : preferred_for

    PURCHASE_REQUISITIONS ||--|{ REQUISITION_ITEMS : contains
    SUPPLIERS ||--o{ REQUISITION_ITEMS : suggested_for

    PURCHASE_REQUISITIONS ||--o{ APPROVAL_STEPS : requires
    APPROVAL_RULES ||--o{ APPROVAL_STEPS : generates
    USERS ||--o{ APPROVAL_STEPS : assigned_delegated_or_acts

    PURCHASE_REQUISITIONS ||--o| PURCHASE_ORDERS : converts_to
    SUPPLIERS ||--o{ PURCHASE_ORDERS : fulfills
    DEPARTMENTS ||--o{ PURCHASE_ORDERS : charged_to
    USERS ||--o{ PURCHASE_ORDERS : buys

    PURCHASE_ORDERS ||--|{ PO_ITEMS : contains
    REQUISITION_ITEMS ||--o{ PO_ITEMS : sourced_from

    PURCHASE_ORDERS ||--o{ GOODS_RECEIPTS : receives
    USERS ||--o{ GOODS_RECEIPTS : inspects
    GOODS_RECEIPTS ||--|{ GOODS_RECEIPT_ITEMS : records
    PO_ITEMS ||--o{ GOODS_RECEIPT_ITEMS : fulfills

    USERS ||--o{ AUDIT_LOGS : triggers
```
