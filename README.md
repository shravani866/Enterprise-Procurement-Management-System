# Enterprise Procurement System

Centralized procurement platform built with **Java 17+**, **Spring Boot 3.4**, **PostgreSQL**, **Flyway**, **Spring Security + JWT**, **Thymeleaf + Bootstrap 5**, **Chart.js**, and **OpenAPI/Swagger** (Vidzai Digital / Infosys Intern Spec).

## Milestone Progress
- **Milestone 1 (Completed):** Maven project, `dev`/`local`/`test`/`prod` profiles, PostgreSQL `docker-compose.yml`, Flyway schema + seed data, JPA domain layer, health API, Swagger UI, and architecture docs.
- **Milestone 2 (Completed):** Supplier Management (APIs + UI), Master Data Management (Departments, Categories, Approval Rules APIs + UI), Purchase Requisition Management, State-Machine Workflow Engine (multi-level routing, approve/reject/return-for-changes, reassignment/delegation, scheduled SLA escalation), and Thymeleaf + Bootstrap 5 UI.
- **Milestone 3 (Completed):** Purchase Order Domain & State-Machine Lifecycle (`PurchaseOrderService`, `PurchaseOrderStateMachine`), Goods Receipt Management (`GoodsReceiptService` with pessimistic row locking, partial/complete receipts, discrepancy inspection, cumulative tracking), Real-Time Procurement Analytics (`ProcurementAnalyticsService`, Chart.js Dashboard), and In-Memory Report Exports (`ReportExportService` generating 7-sheet `.xlsx` via Apache POI & paginated `.pdf` via OpenPDF).
- **Milestone 4 (Completed):** BCrypt + HS256 JWT authentication (`JwtService`, `JwtAuthenticationFilter`, `AuthController`, `AuthService`), Thymeleaf `/login` & `/ui/profile` pages, 6-role RBAC enforcement via Spring Security `@EnableMethodSecurity` & `@PreAuthorize`, JSON 401/403 error handlers, filterable Audit Log API & UI with client IP capture (`AuditLogController`, `AuditLogUiController`), and multi-stage Docker + `prod` profile deployment (`Dockerfile`, `.dockerignore`, `docker-compose.yml`, `.env.example`, `application-prod.yml`).

## Documentation
- [Architecture Overview](docs/architecture.md)
- [Database ERD (Mermaid)](docs/erd.md)
- [Workflow Architecture & State Machines](docs/workflow.md)
- [REST API Specification](docs/api-spec.md)
- [Environment & Database Setup](docs/setup.md)

## Quick Start & Database Configuration

### 1. Run Full Stack with Docker Compose (`prod` profile)
```bash
cp .env.example .env
# Edit .env and set strong DB_PASSWORD and a >= 32-byte JWT_SECRET
docker compose up -d --build
```

### 2. Run Locally with PostgreSQL (`docker-compose.yml` — `dev` profile)
Ensure PostgreSQL is running (default `dev` datasource `jdbc:postgresql://localhost:5432/procurement_db` configured in `src/main/resources/application-dev.yml`, with Flyway migrations `V1`–`V4` in `src/main/resources/db/migration`):
```bash
docker compose up -d postgres
mvn spring-boot:run
```

### 3. Run Locally Without Docker (`local` profile — H2 PostgreSQL-Compatibility Mode)
Runs with in-memory H2 configured in `MODE=PostgreSQL` with Flyway migrations (`V1`–`V4`) applied automatically at startup:
```bash
mvn spring-boot:run -Dspring-boot.run.profiles=local
```

### 4. Run Automated Tests (`test` profile)
```bash
mvn test
```

## Web Portal & API Endpoints
- **Sign In & Profile:** `http://localhost:8080/login` and `http://localhost:8080/ui/profile`
- **Dashboard:** `http://localhost:8080/`
- **Requisitions & My Requests:** `http://localhost:8080/ui/requisitions`
- **New Requisition:** `http://localhost:8080/ui/requisitions/new`
- **Pending Approvals Inbox:** `http://localhost:8080/ui/approvals`
- **Suppliers:** `http://localhost:8080/ui/suppliers`
- **Purchase Orders (List, Lifecycle Actions & Fulfillment):** `http://localhost:8080/ui/purchase-orders`
- **Goods Receipts (Registration & History):** `http://localhost:8080/ui/goods-receipts`
- **Analytics & Reports Dashboard (Chart.js):** `http://localhost:8080/ui/analytics`
- **Master Data & Approval Rules:** `http://localhost:8080/ui/master-data`
- **Security & Compliance Audit Logs (`ADMIN` / `AUDITOR`):** `http://localhost:8080/ui/audit-logs`
- **Authentication APIs:** `POST /api/v1/auth/login`, `GET /api/v1/auth/me`, `POST /api/v1/auth/register` (`ADMIN`), `POST /api/v1/auth/logout`
- **Audit Log APIs (`ADMIN` / `AUDITOR`):** `GET /api/v1/audit-logs`, `GET /api/v1/audit-logs/{id}`
- **Procurement Analytics APIs:** `http://localhost:8080/api/v1/analytics/summary`
- **Excel Report Download (`.xlsx`):** `http://localhost:8080/api/v1/reports/procurement.xlsx` (supports optional `?startDate=YYYY-MM-DD&endDate=YYYY-MM-DD`)
- **PDF Report Download (`.pdf`):** `http://localhost:8080/api/v1/reports/procurement.pdf` (supports optional `?startDate=YYYY-MM-DD&endDate=YYYY-MM-DD`)
- **Health API (Public):** `http://localhost:8080/api/v1/health`
- **Swagger UI:** `http://localhost:8080/swagger-ui.html`

## Seeded Demo Accounts (Non-Production Profiles Only)
Password for seeded demo accounts in `dev` / `local` / `test` (`procurement.security.demo-credentials-enabled=true`): `Procurement@123` (disabled in `prod` via `ProcurementUserDetailsService`).

| Username | Role | Department |
| :--- | :--- | :--- |
| `admin` | `ADMIN` | IT |
| `proc.manager` | `PROCUREMENT_MANAGER` | OPS |
| `approver.it` | `APPROVER` | IT |
| `requester.it` | `REQUESTER` | IT |
| `supplier.mgr` | `SUPPLIER_MANAGER` | OPS |
| `auditor` | `AUDITOR` | FIN |
