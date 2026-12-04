# Environment Setup Guide

## Prerequisites
- **Java 17+** (`java -version`)
- **Maven 3.9+** (`mvn -version`)
- **Docker & Docker Compose** (optional for local `local`/`test` runs; required for containerized PostgreSQL and production deployment)

## Application Profiles
| Profile | Database | Flyway (`V1`–`V4`) | Demo Credentials | Purpose |
| :--- | :--- | :--- | :--- | :--- |
| `dev` (default) | PostgreSQL (`localhost:5432/procurement_db`) | Enabled | Enabled | Local development against PostgreSQL (`docker-compose.yml`) |
| `local` | H2 in-memory (`MODE=PostgreSQL`) | Enabled | Enabled | Zero-dependency local startup with `/h2-console` |
| `test` | H2 in-memory (`MODE=PostgreSQL`) | Enabled | Enabled | Automated JUnit 5 / Spring Boot tests |
| `prod` | PostgreSQL (`DB_URL` env var) | Enabled | **Disabled** | Production deployment (`JWT_SECRET`, `DB_*` required) |

## Environment Variables (Production & Docker)
See [`.env.example`](../.env.example) for the complete template:
- `SPRING_PROFILES_ACTIVE`: Active profile (`prod`, `dev`, `local`)
- `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`: PostgreSQL JDBC URL and credentials
- `JWT_SECRET`: HS256 signing key (**minimum 32 bytes / 256 bits required**; fail-fast on startup if missing or too short)
- `JWT_EXPIRATION_MS`: Token lifetime in milliseconds (default `86400000` / 24h)
- `procurement.security.demo-credentials-enabled`: `true` in `application.yml`, explicitly `false` in `application-prod.yml` (blocks default seeded BCrypt demo hashes in production)
- `procurement.workflow.escalation-check-ms`: Interval in milliseconds for `WorkflowAutomationService.processTimedOutSteps()` (default `60000`)

## Running with Docker Compose (App + PostgreSQL)
```bash
cp .env.example .env
# Update POSTGRES_PASSWORD, DB_PASSWORD, and JWT_SECRET in .env
docker compose up -d --build
```
The `app` container builds from [`Dockerfile`](../Dockerfile) using a multi-stage Maven + Eclipse Temurin 17 JRE image, runs as a non-root user, waits for `postgres` healthcheck readiness, and exposes `http://localhost:8080`.

## Running with Local PostgreSQL (`dev` profile)
```bash
docker compose up -d postgres
mvn spring-boot:run
```

## Running Without Docker (`local` profile — H2 PostgreSQL Mode)
```bash
mvn spring-boot:run -Dspring-boot.run.profiles=local
```

## Packaging & Automated Tests
```bash
mvn test
mvn clean package -DskipTests
```

## Web UI & API URLs
- **Sign In:** http://localhost:8080/login
- **User Profile:** http://localhost:8080/ui/profile
- **Dashboard:** http://localhost:8080/
- **My Requests / Requisitions:** http://localhost:8080/ui/requisitions
- **New Requisition Form:** http://localhost:8080/ui/requisitions/new
- **Pending My Approval Inbox:** http://localhost:8080/ui/approvals
- **Suppliers Directory:** http://localhost:8080/ui/suppliers
- **Purchase Orders:** http://localhost:8080/ui/purchase-orders
- **Goods Receipts:** http://localhost:8080/ui/goods-receipts
- **Analytics & Reports:** http://localhost:8080/ui/analytics
- **Master Data & Approval Rules:** http://localhost:8080/ui/master-data
- **Audit Logs (`ADMIN` / `AUDITOR`):** http://localhost:8080/ui/audit-logs
- **Health Endpoint (Public):** http://localhost:8080/api/v1/health
- **Swagger UI:** http://localhost:8080/swagger-ui.html
- **OpenAPI Spec JSON:** http://localhost:8080/v3/api-docs
- **H2 Console (`local` profile only):** http://localhost:8080/h2-console
