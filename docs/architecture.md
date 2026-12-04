# System Architecture — Enterprise Procurement System

## 1. Overview
The Enterprise Procurement System is a modular monolith built with **Spring Boot 3.x** (Java 17+) and **PostgreSQL**, providing both a RESTful API for enterprise system integration and a server-rendered **Thymeleaf + Bootstrap 5 + Chart.js** web portal.

## 2. Layered Package Architecture
All source code under `com.vidzai.procurement` follows strict separation of concerns:

| Layer | Package | Responsibility |
| :--- | :--- | :--- |
| Presentation / API | `controller` | REST endpoints (`/api/v1/**`) and Thymeleaf MVC routes. Accepts/returns DTOs only; never exposes JPA entities. |
| Mapping | `mapper` | Converts between DTOs and JPA entities cleanly. |
| Business Logic | `service` | Transactional business workflows, approval routing, PO lifecycle rules, and analytics aggregation. |
| Data Access | `repository` | Spring Data JPA repositories and custom aggregate queries. |
| Domain Model | `entity`, `entity.enums` | Normalized JPA entities mapped to Flyway-managed tables. |
| Cross-Cutting | `config`, `exception`, `security` | OpenAPI docs, `GlobalExceptionHandler` (`ApiError`), JWT/RBAC security configuration. |

## 3. Core Engineering Guarantees
- **Schema Governance:** `spring.jpa.hibernate.ddl-auto=validate` guarantees JPA entity mappings stay strictly synchronized with Flyway migrations (`V1__init_schema.sql`, `V2__seed_demo_data.sql`, `V3__milestone2_workflow_extensions.sql`, `V4__sync_demo_password_hash.sql`).
- **Monetary Precision:** All currency and budget columns use `NUMERIC(19, 2)` in SQL and `java.math.BigDecimal` (scale 2, `RoundingMode.HALF_UP`) in Java.
- **Concurrency Safety:**
  - `PurchaseRequisition` and `PurchaseOrder` use optimistic locking (`@Version`) to prevent lost updates during concurrent approvals, draft edits, or receipts, returning HTTP `409 Conflict` via `GlobalExceptionHandler`.
  - `GoodsReceiptService` additionally acquires a pessimistic write lock (`PurchaseOrderRepository.findByIdForUpdate`) and verifies optional `expectedPoVersion` tokens to prevent concurrent over-receiving across transactions.
- **Consistent Error Contract:** All exceptions normalize to the `ApiError` JSON structure (`timestamp`, `status`, `error`, `message`, `path`, `fieldErrors`), including Bean Validation (`400`), type mismatches (`400`), missing records (`404`), lock/constraint conflicts (`409`), and business rule violations (`422`).

## 4. Module Boundaries & Cross-Module Relationships (Vidzai Digital Spec)
1. **Procurement Master Data Management (`MasterDataService`, `SupplierService`):** Departments, procurement categories, supplier onboarding/validation, compliance documents, performance ratings, and approval hierarchy rules.
2. **Procurement Workflow Automation Engine (`RequisitionService`, `RequisitionStateMachine`, `ApprovalChainResolver`, `WorkflowAutomationService`):** Purchase requisitions, rule-based multi-level `ApprovalStep` generation, routing, SLA timeout/escalation, reassignment, and rejection handling.
3. **Purchase Order Management System (`PurchaseOrderService`, `PurchaseOrderStateMachine`, `PurchaseOrderController`, `PurchaseOrderUiController`):**
   - Converts `APPROVED` `PurchaseRequisition` records (1:1 via `uk_po_requisition`) into `DRAFT` `PurchaseOrder` entities while transitioning the requisition to `CONVERTED_TO_PO`.
   - Validates `ACTIVE` `Supplier` assignments, copies requisition line items to `POItem` rows with `BigDecimal` totals, enforces `PurchaseOrderStateMachine` lifecycle rules (`DRAFT -> ISSUED -> ACKNOWLEDGED -> PARTIALLY_RECEIVED -> RECEIVED -> CLOSED` and `CANCELLED`), and records `AuditLog` entries (`PURCHASE_ORDER`).
4. **Goods Receipt Tracking (`GoodsReceiptService`, `GoodsReceiptController`):**
   - Records `GoodsReceipt` batches and `GoodsReceiptItem` inspection breakdowns (`quantityAccepted + quantityRejected = quantityReceived`) against eligible POs (`ISSUED`, `ACKNOWLEDGED`, `PARTIALLY_RECEIVED`).
   - Updates cumulative `POItem.quantityReceived`, enforces remaining-quantity ceilings, automatically drives `PurchaseOrderStateMachine` (`RECEIVE_PARTIAL` / `RECEIVE_COMPLETE`), classifies receipts (`PARTIAL`, `COMPLETE`, `DISCREPANCY`), and records `RECEIVE_GOODS` / `STATUS_CHANGE` audit logs.
5. **Procurement Analytics & Reporting (`ProcurementAnalyticsService`, `ReportExportService`, `AnalyticsReportController`, `AnalyticsUiController`):**
   - Uses N+1-free `JOIN FETCH` and `GROUP BY` aggregate queries over committed POs (`ISSUED`, `ACKNOWLEDGED`, `PARTIALLY_RECEIVED`, `RECEIVED`, `CLOSED` — excluding `DRAFT` and `CANCELLED` and avoiding line-item/receipt double-counting) via `Department`, `ProcurementRequisition.category`, and `Supplier`.
   - Powers JSON analytics endpoints (`/api/v1/analytics/**`), the Chart.js analytics dashboard (`/ui/analytics`), and in-memory multi-worksheet Excel (`.xlsx` via Apache POI 5.4.0) and paginated PDF (`.pdf` via OpenPDF 2.0.3) downloads (`/api/v1/reports/**`).
6. **Security, Auditability & Production Deployment (`SecurityConfig`, `JwtService`, `JwtAuthenticationFilter`, `AuthService`, `AuditLogService`, `AuditLogController`):**
   - Dual Spring Security filter chains: stateless JWT Bearer authentication (`@Order(1)` for `/api/v1/**`) with JSON `ApiError` 401/403 handlers (`RestAuthenticationEntryPoint`, `RestAccessDeniedHandler`), and protected Thymeleaf web portal (`@Order(2)`) with BCrypt (cost 10) form login issuing `PROCUREMENT_JWT` HttpOnly cookies and clean logout.
   - Method-level RBAC enforced via `@EnableMethodSecurity` and `@PreAuthorize` across all 6 roles (`ADMIN`, `PROCUREMENT_MANAGER`, `APPROVER`, `REQUESTER`, `SUPPLIER_MANAGER`, `AUDITOR`), with `ProcurementUserDetailsService` blocking default demo hashes in `prod`.
   - `AuditLogService` automatically captures client IP addresses (`X-Forwarded-For`, `X-Real-IP`, `remoteAddr`) and exposes specification-backed filtering and pagination via `/api/v1/audit-logs` and `/ui/audit-logs`.
   - Containerized multi-stage `Dockerfile` + `docker-compose.yml` orchestrating the non-root `app` container and `postgres:16-alpine` using environment-injected secrets (`application-prod.yml`, `.env.example`).
