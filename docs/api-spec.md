# REST API Specification (Milestones 1–4)

**Base Path:** `/api/v1`  
**Swagger UI:** `/swagger-ui.html` (supports JWT Bearer `Authorize`)  
**OpenAPI 3 JSON:** `/v3/api-docs`  
**Authentication:** `Authorization: Bearer <jwt>` header (or `PROCUREMENT_JWT` HttpOnly cookie for Thymeleaf browser sessions). All `/api/v1/**` endpoints require authentication except `POST /api/v1/auth/login` and `GET /api/v1/health`.

## Standard Error Response (`ApiError`)
All validation, security, and domain errors normalize to `ApiError`:
```json
{
  "timestamp": "2026-12-04T12:30:00Z",
  "status": 400,
  "error": "Bad Request",
  "message": "Validation failed",
  "path": "/api/v1/suppliers",
  "fieldErrors": [{ "field": "taxId", "message": "Tax ID must be a valid 15-char GSTIN (e.g. 29ABCDE1234F1Z5) or TAX-CC-XXXXXX format" }]
}
```
Common HTTP status codes: `200 OK`, `201 Created`, `400 Bad Request` (Bean Validation), `401 Unauthorized` (missing/expired/invalid JWT via `RestAuthenticationEntryPoint`), `403 Forbidden` (insufficient role via `RestAccessDeniedHandler` / `@PreAuthorize`), `404 Not Found` (`ResourceNotFoundException`), `409 Conflict` (`OptimisticLockException` / DB constraint), `422 Unprocessable Entity` (`BusinessRuleException`).

---

## 0. Authentication & Users (`AuthController`)
| Method | Path | Access / Roles | Request / Params | Response DTO | Status Codes |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/auth/login` | Public | `LoginRequest` (`@Valid`: `username`, `password`) | `AuthResponse` (`token`, `tokenType`, `expiresInSeconds`, `userId`, `username`, `fullName`, `roles`) | `200`, `400`, `401` |
| `GET` | `/api/v1/auth/me` | Authenticated | — | `UserSummaryResponse` | `200`, `401` |
| `POST` | `/api/v1/auth/register` | `ADMIN` | `UserCreateRequest` (`@Valid`: `username`, `email`, `password`, `fullName`, `departmentId`, `roles`) | `UserSummaryResponse` (`Location` header) | `201`, `400`, `401`, `403`, `422` |
| `POST` | `/api/v1/auth/logout` | Authenticated | — | `{"message": "Signed out cleanly"}` (clears `PROCUREMENT_JWT` cookie) | `200`, `401` |

---

## 1. System Diagnostics (`HealthController`)
| Method | Path | Access / Roles | Request / Params | Response DTO | Status Codes |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/health` | Public | — | `HealthStatusResponse` | `200` |

---

## 2. Supplier Management (`SupplierController`)
| Method | Path | Request / Params | Response DTO | Status Codes |
| :--- | :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/suppliers` | `?status=` (`SupplierStatus`, optional) | `List<SupplierResponse>` | `200` |
| `GET` | `/api/v1/suppliers/{id}` | Path `id` | `SupplierResponse` | `200`, `404` |
| `POST` | `/api/v1/suppliers` | `SupplierRequest` (`@Valid`), optional `X-User` | `SupplierResponse` (`Location` header) | `201`, `400`, `422` |
| `PUT` | `/api/v1/suppliers/{id}` | `SupplierRequest` (`@Valid`), optional `X-User` | `SupplierResponse` | `200`, `400`, `404`, `422` |
| `POST` | `/api/v1/suppliers/{id}/status` | `SupplierStatusActionRequest` (`@Valid`), optional `X-User` | `SupplierResponse` | `200`, `400`, `404`, `422` |
| `PATCH` | `/api/v1/suppliers/{id}/rating` | `SupplierRatingRequest` (`@Valid`), optional `X-User` | `SupplierResponse` | `200`, `400`, `404` |
| `POST` | `/api/v1/suppliers/{id}/compliance-docs` | `ComplianceDocRequest` (`@Valid`), optional `X-User` | `SupplierResponse` | `201`, `400`, `404` |
| `POST` | `/api/v1/suppliers/{id}/compliance-docs/{docId}/verify` | Path `id`, `docId`, optional `X-User` | `SupplierResponse` | `200`, `404` |

---

## 3. Master Data (`MasterDataController`)
| Method | Path | Request / Params | Response DTO | Status Codes |
| :--- | :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/departments` | — | `List<DepartmentResponse>` | `200` |
| `POST` | `/api/v1/departments` | `DepartmentRequest` (`@Valid`), optional `X-User` | `DepartmentResponse` (`Location` header) | `201`, `400`, `422` |
| `PUT` | `/api/v1/departments/{id}` | `DepartmentRequest` (`@Valid`), optional `X-User` | `DepartmentResponse` | `200`, `400`, `404`, `422` |
| `GET` | `/api/v1/categories` | — | `List<CategoryResponse>` | `200` |
| `POST` | `/api/v1/categories` | `CategoryRequest` (`@Valid`), optional `X-User` | `CategoryResponse` (`Location` header) | `201`, `400`, `404`, `422` |
| `PATCH` | `/api/v1/categories/{id}/active` | `?active=true\|false`, optional `X-User` | `CategoryResponse` | `200`, `404` |
| `GET` | `/api/v1/approval-rules` | — | `List<ApprovalRuleResponse>` | `200` |
| `POST` | `/api/v1/approval-rules` | `ApprovalRuleRequest` (`@Valid`), optional `X-User` | `ApprovalRuleResponse` (`Location` header) | `201`, `400`, `404`, `422` |
| `PUT` | `/api/v1/approval-rules/{id}` | `ApprovalRuleRequest` (`@Valid`), optional `X-User` | `ApprovalRuleResponse` | `200`, `400`, `404`, `422` |
| `PATCH` | `/api/v1/approval-rules/{id}/active` | `?active=true\|false`, optional `X-User` | `ApprovalRuleResponse` | `200`, `404` |

---

## 4. Purchase Requisitions (`RequisitionController`)
| Method | Path | Request / Params | Response DTO | Status Codes |
| :--- | :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/requisitions` | `?mine=true\|false` (default `false`), optional `X-User` | `List<RequisitionResponse>` | `200` |
| `GET` | `/api/v1/requisitions/{id}` | Path `id` | `RequisitionResponse` | `200`, `404` |
| `POST` | `/api/v1/requisitions` | `RequisitionRequest` (`@Valid`, with `@Valid List<RequisitionItemRequest>`), optional `X-User` | `RequisitionResponse` (`Location` header) | `201`, `400`, `404`, `422` |
| `PUT` | `/api/v1/requisitions/{id}` | `RequisitionRequest` (`@Valid`), optional `X-User` | `RequisitionResponse` | `200`, `400`, `404`, `409`, `422` |
| `POST` | `/api/v1/requisitions/{id}/submit` | Path `id`, optional `X-User` | `RequisitionResponse` | `200`, `404`, `422` |
| `POST` | `/api/v1/requisitions/{id}/cancel` | `?reason=` (optional), optional `X-User` | `RequisitionResponse` | `200`, `404`, `422` |
| `GET` | `/api/v1/requisitions/{id}/approval-steps` | Path `id` | `List<ApprovalStepResponse>` | `200`, `404` |

---

## 5. Approval Workflow (`ApprovalWorkflowController`)
| Method | Path | Request / Params | Response DTO | Status Codes |
| :--- | :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/approvals/pending` | optional `X-User` | `List<WorkflowInboxItemResponse>` | `200` |
| `POST` | `/api/v1/approvals/{stepId}/approve` | `ApprovalActionRequest` (optional), optional `X-User` | `RequisitionResponse` | `200`, `400`, `404`, `422` |
| `POST` | `/api/v1/approvals/{stepId}/reject` | `ApprovalActionRequest` (`@Valid`, comments required), optional `X-User` | `RequisitionResponse` | `200`, `400`, `404`, `422` |
| `POST` | `/api/v1/approvals/{stepId}/return-for-changes` | `ApprovalActionRequest` (`@Valid`, comments required), optional `X-User` | `RequisitionResponse` | `200`, `400`, `404`, `422` |
| `POST` | `/api/v1/approvals/{stepId}/escalate` | `ApprovalActionRequest` (optional), optional `X-User` | `RequisitionResponse` | `200`, `400`, `404`, `422` |
| `POST` | `/api/v1/approvals/{stepId}/reassign` | `ReassignmentRequest` (`@Valid`), optional `X-User` | `RequisitionResponse` | `200`, `400`, `404`, `422` |
| `POST` | `/api/v1/approvals/process-timeouts` | — | `{"processedCount": <int>}` | `200` |

---

## 6. Purchase Orders (`PurchaseOrderController`)
| Method | Path | Request / Params | Response DTO | Status Codes |
| :--- | :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/purchase-orders` | `?status=` (`POStatus`), `?supplierId=`, `?departmentId=` (all optional) | `List<PurchaseOrderResponse>` | `200`, `400` |
| `GET` | `/api/v1/purchase-orders/{id}` | Path `id` | `PurchaseOrderResponse` | `200`, `404` |
| `GET` | `/api/v1/purchase-orders/{id}/history` | Path `id` | `List<AuditLogResponse>` | `200`, `404` |
| `POST` | `/api/v1/purchase-orders` | `PurchaseOrderCreateRequest` (`@Valid`), optional `X-User` | `PurchaseOrderResponse` (`Location` header) | `201`, `400`, `404`, `422` |
| `POST` | `/api/v1/purchase-orders/from-requisition/{requisitionId}` | Path `requisitionId`, optional `PurchaseOrderUpdateRequest` (`@Valid`), optional `X-User` | `PurchaseOrderResponse` (`Location` header) | `201`, `400`, `404`, `422` |
| `PUT` | `/api/v1/purchase-orders/{id}` | Path `id`, `PurchaseOrderUpdateRequest` (`@Valid`), optional `X-User` (`DRAFT` only) | `PurchaseOrderResponse` | `200`, `400`, `404`, `409`, `422` |
| `POST` | `/api/v1/purchase-orders/{id}/issue` | Path `id`, optional `X-User` (`DRAFT -> ISSUED`) | `PurchaseOrderResponse` | `200`, `404`, `409`, `422` |
| `POST` | `/api/v1/purchase-orders/{id}/acknowledge` | Path `id`, optional `POActionRequest` (`@Valid`), optional `X-User` (`ISSUED -> ACKNOWLEDGED`) | `PurchaseOrderResponse` | `200`, `400`, `404`, `409`, `422` |
| `POST` | `/api/v1/purchase-orders/{id}/close` | Path `id`, optional `X-User` (`RECEIVED -> CLOSED`) | `PurchaseOrderResponse` | `200`, `404`, `409`, `422` |
| `POST` | `/api/v1/purchase-orders/{id}/cancel` | Path `id`, `POActionRequest` (`@Valid`, reason required), optional `X-User` | `PurchaseOrderResponse` | `200`, `400`, `404`, `409`, `422` |

### Key Purchase Order Payload Shapes
- **`PurchaseOrderCreateRequest`:** `{ "requisitionId": Long (required), "supplierId": Long (optional if requisition has preferredSupplier), "paymentTerms": String, "shippingAddress": String, "expectedDeliveryDate": LocalDate }`
- **`PurchaseOrderUpdateRequest`:** `{ "supplierId": Long, "paymentTerms": String, "shippingAddress": String, "expectedDeliveryDate": LocalDate }`
- **`POActionRequest`:** `{ "reason": String (max 500; required on cancel), "expectedDeliveryDate": LocalDate }`
- **`PurchaseOrderResponse`:** includes `id`, `poNumber`, `requisitionId`, `requisitionNumber`, `supplierId`, `supplierCode`, `supplierName`, `departmentId`, `departmentName`, `buyerUsername`, `status`, `totalAmount`, `currency`, `paymentTerms`, `shippingAddress`, `expectedDeliveryDate`, `issuedAt`, `acknowledgedAt`, `closedAt`, `cancellationReason`, `version`, `fulfillmentPercentage`, `items` (`List<POItemResponse>` with `quantityOrdered`, `quantityReceived`, `quantityPending`), `createdAt`, `updatedAt`.

---

## 7. Goods Receipts (`GoodsReceiptController`)
| Method | Path | Request / Params | Response DTO | Status Codes |
| :--- | :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/goods-receipts` | `GoodsReceiptCreateRequest` (`@Valid`), optional `X-User` | `GoodsReceiptResponse` (`Location` header) | `201`, `400`, `404`, `409`, `422` |
| `GET` | `/api/v1/goods-receipts` | `?purchaseOrderId=`, `?status=` (`GoodsReceiptStatus`, optional) | `List<GoodsReceiptResponse>` | `200`, `400`, `404` |
| `GET` | `/api/v1/goods-receipts/{id}` | Path `id` | `GoodsReceiptResponse` | `200`, `404` |
| `GET` | `/api/v1/goods-receipts/purchase-order/{purchaseOrderId}` | Path `purchaseOrderId` | `List<GoodsReceiptResponse>` | `200`, `404` |
| `GET` | `/api/v1/goods-receipts/purchase-order/{purchaseOrderId}/summary` | Path `purchaseOrderId` | `POReceiptSummaryResponse` | `200`, `404` |

### Key Goods Receipt Payload Shapes
- **`GoodsReceiptCreateRequest`:** `{ "purchaseOrderId": Long (required), "receivedAt": Instant (optional), "deliveryNoteRef": String, "inspectionNotes": String, "expectedPoVersion": Long (optional optimistic lock guard), "items": [GoodsReceiptItemRequest...] (non-empty) }`
- **`GoodsReceiptItemRequest`:** `{ "poItemId": Long (required), "quantityReceived": Integer (>= 1), "quantityAccepted": Integer (>= 0, optional), "quantityRejected": Integer (>= 0, optional), "remarks": String }` (`quantityAccepted + quantityRejected == quantityReceived`)
- **`GoodsReceiptResponse`:** includes `id`, `receiptNumber`, `purchaseOrderId`, `poNumber`, `purchaseOrderStatus`, `poVersion`, `supplierId`, `supplierName`, `receivedByUsername`, `receivedAt`, `deliveryNoteRef`, `status` (`PARTIAL | COMPLETE | DISCREPANCY`), `inspectionNotes`, `totalReceivedValue`, `items` (`List<GoodsReceiptItemResponse>` tracking `quantityOrdered`, `previouslyReceivedQuantity`, `quantityReceived`, `quantityAccepted`, `quantityRejected`, `cumulativeReceivedQuantity`, `remainingQuantity`), `createdAt`.
- **`POReceiptSummaryResponse`:** includes PO metadata, `totalOrderAmount`, `totalReceivedValue`, `outstandingValue`, `totalOrderedQuantity`, `totalReceivedQuantity`, `totalRemainingQuantity`, `fulfillmentPercentage`, `items` (`List<POItemReceiptStatusResponse>`), and `receipts` (`List<GoodsReceiptResponse>`).

---

## 8. Procurement Analytics & Report Exports (`AnalyticsReportController`)
All analytics endpoints accept optional ISO-8601 date filters `?startDate=YYYY-MM-DD&endDate=YYYY-MM-DD` (returning `422` if `startDate > endDate`, `400` on malformed dates).

| Method | Path | Request / Params | Response / Content-Type | Status Codes |
| :--- | :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/analytics/summary` | `?startDate=`, `?endDate=` | `ProcurementKpiSummaryResponse` (`application/json`) | `200`, `400`, `422` |
| `GET` | `/api/v1/analytics/spend/departments` | `?startDate=`, `?endDate=` | `List<DepartmentSpendResponse>` (`application/json`) | `200`, `400`, `422` |
| `GET` | `/api/v1/analytics/spend/categories` | `?startDate=`, `?endDate=` | `List<CategorySpendResponse>` (`application/json`) | `200`, `400`, `422` |
| `GET` | `/api/v1/analytics/spend/suppliers` | `?startDate=`, `?endDate=` | `List<SupplierSpendResponse>` (`application/json`) | `200`, `400`, `422` |
| `GET` | `/api/v1/analytics/spend/monthly-trends` | `?startDate=`, `?endDate=` | `List<MonthlySpendTrendResponse>` (`application/json`) | `200`, `400`, `422` |
| `GET` | `/api/v1/analytics/suppliers/performance` | `?startDate=`, `?endDate=`, `?status=` (`SupplierStatus`, optional) | `List<SupplierPerformanceResponse>` (`application/json`) | `200`, `400`, `422` |
| `GET` | `/api/v1/analytics/orders-receipts/stats` | `?startDate=`, `?endDate=` | `OrderAndReceiptStatsResponse` (`application/json`) | `200`, `400`, `422` |
| `GET` | `/api/v1/reports/procurement.xlsx` | `?startDate=`, `?endDate=` | Excel binary (`application/vnd.openxmlformats-officedocument.spreadsheetml.sheet`, `Content-Disposition: attachment`) | `200`, `400`, `422` |
| `GET` | `/api/v1/reports/procurement.pdf` | `?startDate=`, `?endDate=` | PDF binary (`application/pdf`, `Content-Disposition: attachment`) | `200`, `400`, `422` |

---

## 9. Security & Compliance Audit Logs (`AuditLogController`)
Restricted to `ADMIN` and `AUDITOR` roles.

| Method | Path | Access / Roles | Request / Params | Response DTO | Status Codes |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/audit-logs` | `ADMIN`, `AUDITOR` | `?entityType=`, `?action=` (`AuditAction`), `?actorUsername=`, `?startDate=YYYY-MM-DD`, `?endDate=YYYY-MM-DD`, `?q=`, `?page=0`, `?size=25` | `AuditLogPageResponse` (`content` of `AuditLogResponse` including `ipAddress`, `page`, `size`, `totalElements`, `totalPages`) | `200`, `400`, `401`, `403`, `422` |
| `GET` | `/api/v1/audit-logs/{id}` | `ADMIN`, `AUDITOR` | Path `id` | `AuditLogResponse` | `200`, `401`, `403`, `404` |

## 10. RBAC Summary Matrix (REST & UI)
- **`ADMIN`**: Full system configuration (Master Data writes, User registration), Audit Logs, Analytics/Reports, and all operational modules.
- **`PROCUREMENT_MANAGER`**: Purchase Orders, Goods Receipts, Approvals (including reassign & SLA timeouts), Requisitions, Analytics & Report Exports.
- **`APPROVER`**: Requisition creation/submission and Level-1/assigned Approval inbox actions.
- **`REQUESTER`**: Requisition creation, editing, submission, and cancellation; read access to master data/suppliers/POs.
- **`SUPPLIER_MANAGER`**: Supplier onboarding, updates, status lifecycle, ratings, and compliance document verification.
- **`AUDITOR`**: Read-only access across procurement records, Analytics & Report Exports (`/api/v1/analytics/**`, `/api/v1/reports/**`, `/ui/analytics`), and Audit Logs (`/api/v1/audit-logs/**`, `/ui/audit-logs`). All mutating operations return `403 Forbidden`.
