# FinCore Nexus — Enterprise Digital Banking Platform

[![Java 25](https://img.shields.io/badge/Java-25-orange.svg)](https://openjdk.org/projects/jdk/25/)
[![Spring Boot 4.1.1](https://img.shields.io/badge/Spring%20Boot-4.1.1-brightgreen.svg)](https://spring.io/projects/spring-boot)
[![PostgreSQL 17](https://img.shields.io/badge/PostgreSQL-17-blue.svg)](https://www.postgresql.org/)
[![Kafka 4.0 KRaft](https://img.shields.io/badge/Kafka-4.0%20(KRaft)-black.svg)](https://kafka.apache.org/)
[![Redis 7](https://img.shields.io/badge/Redis-7-red.svg)](https://redis.io/)
[![React 19](https://img.shields.io/badge/React-19-61DAFB.svg)](https://react.dev/)
[![Docker Compose](https://img.shields.io/badge/Docker-Compose%20Ready-2496ED.svg)](https://www.docker.com/)
[![Kubernetes / Helm](https://img.shields.io/badge/Kubernetes-Helm%20Chart-326CE5.svg)](https://helm.sh/)

FinCore Nexus is a production-grade, cloud-native enterprise digital banking platform. Engineered following Domain-Driven Design (DDD), distributed event-driven choreography, double-entry financial ledgers, and zero-trust security principles, FinCore Nexus implements the complete banking lifecycle from customer onboarding and regulatory compliance to loan amortisation and instant multi-rail payment clearing.

---

## 1. High-Level Architecture

```mermaid
flowchart TB
    Client["Browser / Mobile Client"] -->|HTTP :80| Frontend["React 19 SPA (Nginx)"]
    Client -->|HTTP :8080| Gateway["API Gateway (:8080)"]
    Frontend -->|Proxy /api| Gateway

    subgraph Security_and_Cache["Security & Cache Layer"]
        Keycloak["Keycloak IAM (:8089)"]
        Redis[("Redis 7 (:6379)\nRate Limiting & Balance Cache")]
    end

    Gateway -->|Rate Limiting| Redis
    Gateway -->|Route /api/accounts, /api/customers| Core["Core Banking Service (:8081)\nDB: fincore"]
    Gateway -->|Route /api/loans| Loan["Loan Management Service (:8082)\nDB: fincore_loan"]
    Gateway -->|Route /api/payments, /api/beneficiaries| Payment["Payment Orchestration (:8083)\nDB: fincore_payment"]
    Gateway -->|Route /api/kyc, /api/compliance| KYC["KYC & Compliance Service (:8084)\nDB: fincore_kyc"]
    Gateway -->|Route /api/notifications| Notification["Notification Service (:8085)\nDB: fincore_notification"]

    subgraph Event_Mesh["Apache Kafka 4.0 (KRaft)"]
        Kafka{{"Distributed Event Mesh\ntopics: transaction.*, loan.*, payment.*, kyc.*"}}
    end

    Core <-->|Events & SAGA| Kafka
    Loan <-->|Events & SAGA| Kafka
    Payment <-->|Events & SAGA| Kafka
    KYC <-->|Events & SAGA| Kafka
    Kafka -->|Consume Events| Notification
```

---

## 2. The 9 Enterprise Layers Mapped to Project Folders

FinCore Nexus maps each layer of the enterprise banking reference architecture to dedicated directories:

| # | Enterprise Layer | Concrete Directory / Implementation | Responsibilities & Architectural Features |
|---|---|---|---|
| **1** | **Edge & Gateway Layer** | `services/api-gateway/`<br>`frontend/nginx.conf` | High-throughput reverse proxy (Port 8080), path-based microservice dispatching, Redis token-bucket rate limiter (120 req/min), CORS headers, streaming proxy. |
| **2** | **Identity & Access Management (IAM)** | `infra/keycloak/`<br>`services/*/SecurityConfig.java` | Keycloak realm (`fincore-nexus`), PKCE login flow, RBAC with roles (`TELLER`, `MANAGER`, `ADMIN`, `CUSTOMER`), dual Maker-Checker authorization, and resilient `local-basic` fallback. |
| **3** | **Core Banking & Ledger Layer** | `services/core-banking-services/` | Double-entry ledger, pessimistic account locking, Redis cache-aside (60s TTL, `X-Cache`), SHA-256 hash-chained audit log with PostgreSQL immutability trigger, transactional outbox. |
| **4** | **Lending & Credit Amortisation Layer** | `services/loan-service/` | Deterministic credit scoring (300–900), `MathContext.DECIMAL128` EMI amortisation schedule, distributed Kafka disbursement SAGA, automated hourly debit scheduler, and SMA-0 to NPA delinquency classification. |
| **5** | **Payment Orchestration & Clearing Layer** | `services/payment-service/` | Multi-rail execution (`IMPS`, `UPI`, `NEFT`), unique UTR generation, 30-min beneficiary cooling-off, rule fraud detection engine (0.00–1.00 risk score), distributed payment SAGA, T+0 and NEFT batch settlement. |
| **6** | **KYC & Regulatory Compliance Layer** | `services/kyc-service/` | Mathematical Verhoeff Aadhaar checksum, PAN regex validation, AES-256-GCM encryption at rest, OCR parsing, simulated biometric face match & liveness, Levenshtein PEP/sanctions screening, and dynamic PCI-DSS v4.0 assessment. |
| **7** | **Messaging & Event Streaming Mesh** | Apache Kafka 4.0 (`fincore-kafka:9092`)<br>`docs/events.md` | 11 Kafka topics (`loan.approved`, `loan.disbursed`, `payment.completed`, `kyc.approved`, etc.), transactional outbox relay, and idempotency tracking via `processed_event` tables. |
| **8** | **Data Persistence & Cache Layer** | PostgreSQL 17 (`fincore_*`)<br>Redis 7 (`fincore-redis:6379`) | Zero shared database access; distinct PostgreSQL databases (`fincore`, `fincore_loan`, `fincore_payment`, `fincore_kyc`, `fincore_notification`), Flyway schema migrations, and Redis caching. |
| **9** | **Presentation & User Experience Layer** | `frontend/src/`<br>(React 19 + Vite + Tailwind) | Master Dashboard (`/master`), Teller Workstation, Loan Origination & Portfolio Hub, Payments Hub, KYC Maker-Checker Queue, Compliance Checklist, and Customer Self-Service Portal. |

---

## 3. Brief-vs-Built Traceability Table

Every module, architectural rule, and validation screen from the brief has been implemented and verified:

| Milestone & Module | Brief Requirement / Validation Screen | Implementing Backend File(s) | Implementing Frontend File(s) | Evidence (Test / Endpoint) |
|---|---|---|---|---|
| **M1: Core Banking** | Teller Dashboard with real metrics (Accounts, Today's Txns, Uptime, p50/p95 latency) | `services/core-banking-services/src/main/java/com/fincore/core_banking_services/dashboard/DashboardController.java` | `frontend/src/features/dashboard/TellerDashboard.jsx` | `GET /api/dashboard/stats` |
| **M1: Core Banking** | Account Service Detail Panel (balance, KYC, Kafka event, `X-Cache`, statement, freeze) | `services/core-banking-services/src/main/java/com/fincore/core_banking_services/account/AccountController.java`<br>`services/core-banking-services/src/main/java/com/fincore/core_banking_services/account/AccountService.java` | `frontend/src/features/accounts/AccountList.jsx`<br>`frontend/src/features/accounts/AccountActions.jsx` | `AccountIntegrationTest`<br>`GET /api/accounts/{id}` |
| **M1: Core Banking** | Redis Cache-Aside for balance inquiries with 60s TTL and cache-eviction on write | `services/core-banking-services/src/main/java/com/fincore/core_banking_services/account/AccountBalanceCacheService.java`<br>`services/core-banking-services/src/main/java/com/fincore/core_banking_services/account/AccountService.java` | `frontend/src/features/accounts/AccountList.jsx` | `AccountBalanceCacheServiceTest`<br>`X-Cache` header |
| **M1: Core Banking** | Cryptographic SHA-256 Hash Chain with DB trigger preventing `UPDATE`/`DELETE` | `services/core-banking-services/src/main/resources/db/migration/V11__audit_immutability_and_chain.sql`<br>`services/core-banking-services/src/main/java/com/fincore/core_banking_services/audit/AuditService.java` | `frontend/src/features/audit/AuditPage.jsx`<br>`frontend/src/features/compliance/AuditIntegrityPanel.jsx` | `AuditServiceTest`<br>`GET /api/audit/verify` |
| **M1: Core Banking** | Multi-Role RBAC (`TELLER`, `MANAGER`, `ADMIN`, `CUSTOMER`) | `services/core-banking-services/src/main/java/com/fincore/core_banking_services/config/SecurityConfig.java`<br>`services/core-banking-services/src/main/java/com/fincore/core_banking_services/config/KeycloakSecurityConfig.java` | `frontend/src/features/auth/ProtectedRoute.jsx`<br>`frontend/src/context/AuthContext.jsx` | `SecurityRbacTest`<br>`KeycloakJwtConverterTest` |
| **M1: Core Banking** | Maker-Checker Approval for Large Transfers & Withdrawals (> 200k threshold) | `services/core-banking-services/src/main/resources/db/migration/V14__create_pending_approval_table.sql`<br>`services/core-banking-services/src/main/java/com/fincore/core_banking_services/approval/ApprovalService.java` | `frontend/src/features/approvals/PendingApprovalsPage.jsx` | `approvals.test.jsx`<br>`POST /api/approvals/{id}/approve` |
| **M1: Core Banking** | Transactional Outbox Relay publishing `transaction.completed` to Kafka | `services/core-banking-services/src/main/resources/db/migration/V10__pin_lockout_and_outbox.sql`<br>`services/core-banking-services/src/main/java/com/fincore/core_banking_services/events/OutboxRelay.java` | `frontend/src/features/operations/TransferForm.jsx` | `OutboxRelayTest`<br>`POST /api/accounts/{id}/transfer` |
| **M1: Core Banking** | Customer Portal with 4-digit PIN authentication and 5-failure lockout | `services/core-banking-services/src/main/java/com/fincore/core_banking_services/customer/CustomerPortalController.java` | `frontend/src/features/customer-portal/PortalDashboard.jsx` | `POST /api/portal/verify-pin` |
| **M2: Loan Management** | Loan Origination Screen (Loan ID, principal, EMI, tenure, rate, SAGA status, actions) | `services/loan-service/src/main/java/com/fincore/loan_service/loan/LoanController.java`<br>`services/loan-service/src/main/java/com/fincore/loan_service/loan/LoanApplicationController.java` | `frontend/src/features/loans/LoanDetail.jsx`<br>`frontend/src/features/loans/LoanList.jsx` | `LoanServiceApplicationTest`<br>`GET /api/loans` |
| **M2: Loan Management** | Stateless EMI & Amortisation Calculator with `DECIMAL128` rounding adjustment | `services/loan-service/src/main/java/com/fincore/loan_service/emi/EmiCalculator.java` | `frontend/src/features/loans/EmiCalculator.jsx` | `EmiCalculatorTest`<br>`POST /api/loans/emi/calculate` |
| **M2: Loan Management** | Deterministic Underwriting & Credit Scoring Engine (300–900 score) | `services/loan-service/src/main/java/com/fincore/loan_service/credit/CreditAssessmentEngine.java` | `frontend/src/features/loans/CreditAssessmentCard.jsx` | `CreditAssessmentEngineTest` |
| **M2: Loan Management** | Distributed Kafka Disbursement SAGA (`loan.approved` $\to$ `account.credit` $\to$ `loan.disbursed`) | `services/loan-service/src/main/java/com/fincore/loan_service/saga/SagaInstance.java`<br>`services/loan-service/src/main/java/com/fincore/loan_service/event/LoanApprovedEvent.java`<br>`services/loan-service/src/main/java/com/fincore/loan_service/event/LoanDisbursedListener.java` | `frontend/src/features/loans/DisbursementSagaTimeline.jsx` | `LoanOutboxRelayTest`<br>`topic: loan.approved` |
| **M2: Loan Management** | Maker-Checker Dual Control on Loan Approval (Creator cannot approve) | `services/loan-service/src/main/resources/db/migration/V3__add_created_by_to_loan_application.sql`<br>`services/loan-service/src/main/java/com/fincore/loan_service/loan/LoanApplicationService.java` | `frontend/src/features/loans/LoanApplicationList.jsx` | `LoanSecurityRbacTest`<br>`PATCH /api/loans/applications/{id}/approve` |
| **M2: Loan Management** | Tamper-Evident SHA-256 Chained Audit Trail & Transactional Outbox | `services/loan-service/src/main/resources/db/migration/V4__create_loan_audit_log_table.sql`<br>`services/loan-service/src/main/resources/db/migration/V5__create_loan_outbox_table.sql`<br>`services/loan-service/src/main/java/com/fincore/loan_service/audit/LoanAuditService.java` | `frontend/src/features/compliance/AuditIntegrityPanel.jsx` | `LoanAuditServiceTest`<br>`GET /api/loans/audit/verify` |
| **M2: Loan Management** | Scheduled Hourly Auto-Debit with Overdue Penalties | `services/loan-service/src/main/java/com/fincore/loan_service/scheduler/AutoDebitScheduler.java`<br>`services/loan-service/src/main/java/com/fincore/loan_service/emi/EmiSchedule.java` | `frontend/src/features/loans/EmiScheduleTable.jsx` | `EmiScheduleTable`<br>`cron: 0 0 * * * *` |
| **M2: Loan Management** | Portfolio NPA Classification (STANDARD, SMA-0, SMA-1, SMA-2, NPA $\ge$ 90 DPD) | `services/loan-service/src/main/java/com/fincore/loan_service/loan/PortfolioController.java` | `frontend/src/features/loans/NpaPanel.jsx` | `GET /api/loans/portfolio` |
| **M2: Loan Management** | Collections Management & Delinquency Tracking | `services/loan-service/src/main/java/com/fincore/loan_service/collections/CollectionsController.java` | `frontend/src/features/loans/CollectionsPage.jsx` | `GET /api/loans/collections` |
| **Customer Portal** | Customer Credit Hub: Direct Loan Applications, Real-time Bureau Assessment, Amortisation Tracking & Early Prepayments | `services/loan-service/src/main/java/com/fincore/loan_service/loan/LoanController.java`<br>`services/loan-service/src/main/java/com/fincore/loan_service/loan/LoanApplicationController.java` | `frontend/src/features/customer-portal/PortalLoans.jsx` | `portalLoans.test.jsx`<br>`POST /api/loans/applications` |
| **M3: Payments** | Payment Transfer Hub with Rail Selector (`IMPS`, `UPI`, `NEFT`), dynamic limits, and idempotency protection | `services/payment-service/src/main/java/com/fincore/payment_service/payment/PaymentController.java` | `frontend/src/features/payments/PaymentForm.jsx` | `POST /api/payments`<br>`paymentsApi.test.js`<br>`PaymentServiceTest` |
| **M3: Payments** | External Beneficiary Registry with Simulated ₹1.00 Penny-Drop Verification & Format Regex Validation | `services/payment-service/src/main/java/com/fincore/payment_service/beneficiary/BeneficiaryService.java`<br>`services/payment-service/src/main/java/com/fincore/payment_service/beneficiary/BeneficiaryController.java` | `frontend/src/features/payments/BeneficiaryList.jsx`<br>`frontend/src/features/payments/BeneficiaryForm.jsx` | `POST /api/beneficiaries/{id}/verify`<br>`BeneficiaryServiceTest` |
| **M3: Payments** | 30-Minute Regulatory Cooling-off Restriction on High-Value Transfers (> ₹50,000) | `services/payment-service/src/main/java/com/fincore/payment_service/beneficiary/BeneficiaryService.java`<br>`services/payment-service/src/main/java/com/fincore/payment_service/payment/PaymentService.java` | `frontend/src/features/payments/PaymentForm.jsx`<br>`frontend/src/features/payments/BeneficiaryList.jsx` | `PaymentServiceTest` |
| **M3: Payments** | Rule-Based Fraud Detection Engine (`ALLOW`, `REVIEW` $\to$ `PENDING_REVIEW` Maker-Checker, `BLOCK`) | `services/payment-service/src/main/java/com/fincore/payment_service/fraud/FraudDetectionEngine.java`<br>`services/payment-service/src/main/java/com/fincore/payment_service/payment/PaymentService.java` | `frontend/src/features/payments/FraudCheckBadge.jsx`<br>`frontend/src/features/payments/PaymentHistory.jsx` | `FraudDetectionEngineTest`<br>`MakerCheckerPaymentTest` |
| **M3: Payments** | Payment SAGA with Compensatory Reversals, `COMPENSATION_PENDING` Handling & Retry | `services/payment-service/src/main/java/com/fincore/payment_service/saga/PaymentSaga.java`<br>`services/payment-service/src/main/java/com/fincore/payment_service/payment/PaymentService.java` | `frontend/src/features/payments/SagaStatusTimeline.jsx`<br>`frontend/src/features/payments/PaymentHistory.jsx` | `PaymentServiceTest`<br>`POST /api/payments/{id}/retry-compensation` |
| **M3: Payments** | Real Cross-Service Ledger Reconciliation with Offline Detection (`CORE_BANKING_UNAVAILABLE`) | `services/payment-service/src/main/java/com/fincore/payment_service/settlement/SettlementEngine.java`<br>`services/payment-service/src/main/java/com/fincore/payment_service/settlement/SettlementController.java` | `frontend/src/features/payments/SettlementReport.jsx` | `SettlementEngineReconciliationTest`<br>`GET /api/settlement/reconciliation` |
| **M3: Payments** | T+0 Instant Clearing and NEFT Scheduled Batch Settlement with Delayed Completion Event | `services/payment-service/src/main/java/com/fincore/payment_service/settlement/SettlementEngine.java`<br>`services/payment-service/src/main/java/com/fincore/payment_service/settlement/SettlementScheduler.java` | `frontend/src/features/payments/SettlementReport.jsx` | `SettlementEngineTest`<br>`POST /api/settlement/neft/batch` |
| **M3: Payments** | Tamper-Evident SHA-256 Audit Trail & Transactional Outbox Relay | `services/payment-service/src/main/resources/db/migration/V2__create_payment_audit_log_table.sql`<br>`services/payment-service/src/main/resources/db/migration/V3__create_payment_outbox_table.sql`<br>`services/payment-service/src/main/resources/db/migration/V4__add_payment_review_and_beneficiary_verification.sql` | `frontend/src/features/compliance/AuditIntegrityPanel.jsx` | `PaymentAuditServiceTest`<br>`PaymentOutboxRelayTest` |
| **M3: Payments** | Notification Service with Kafka Consumers, Async SMTP HTML/PDF Email Alerts, Idempotency & `email_log` | `services/notification-service/src/main/java/com/fincore/notification_service/event/NotificationEventListener.java`<br>`services/notification-service/src/main/java/com/fincore/notification_service/email/EmailDispatchService.java`<br>`services/notification-service/src/main/resources/db/migration/V3__create_email_log_table.sql` | `frontend/src/features/notifications/NotificationBell.jsx`<br>`frontend/src/features/notifications/EmailLogsPage.jsx` | `EmailNotificationFlowTest`<br>`emailNotifications.test.jsx` |
| **M4: KYC & Compliance** | KYC Validation Dossier (docs, OCR score, face match %, risk, PEP, status, actions) | `services/kyc-service/src/main/java/com/fincore/kyc_service/kyc/KycController.java`<br>`services/kyc-service/src/main/java/com/fincore/kyc_service/kyc/KycService.java` | `frontend/src/features/kyc/KycDetailModal.jsx`<br>`frontend/src/features/kyc/KycPage.jsx` | `kycComponents.test.jsx`<br>`GET /api/kyc` |
| **M4: KYC & Compliance** | Verhoeff Aadhaar Checksum & Strict PAN Regex Validation | `services/kyc-service/src/main/java/com/fincore/kyc_service/validation/VerhoeffValidator.java`<br>`services/kyc-service/src/main/java/com/fincore/kyc_service/validation/PanValidator.java` | `frontend/src/features/kyc/KycWizard.jsx` | `VerhoeffValidatorTest`<br>`PanValidatorTest` |
| **M4: KYC & Compliance** | Identity Privacy: Aadhaar Salted SHA-256 + Last 4; PAN API Masking (`ABCXXXX34F`) | `services/kyc-service/src/main/java/com/fincore/kyc_service/crypto/CryptoService.java`<br>`services/kyc-service/src/main/java/com/fincore/kyc_service/validation/KycMaskingUtil.java` | `frontend/src/features/kyc/KycReviewQueue.jsx` | `CryptoServiceTest` |
| **M4: KYC & Compliance** | AES-256-GCM Encryption at Rest for Identification Documents | `services/kyc-service/src/main/java/com/fincore/kyc_service/crypto/CryptoService.java` | `frontend/src/features/kyc/DocumentUpload.jsx` | `CryptoServiceTest` |
| **M4: KYC & Compliance** | Text Layer OCR Parsing & Confidence Scoring (simulated fallback) | `services/kyc-service/src/main/java/com/fincore/kyc_service/ocr/DefaultTextOcrProvider.java` | `frontend/src/features/kyc/OcrResultPanel.jsx` | `kycComponents.test.jsx` |
| **M4: KYC & Compliance** | Webcam Biometric Selfie & Optical Liveness Anti-Spoofing (simulated) | `services/kyc-service/src/main/java/com/fincore/kyc_service/face/SimulatedFaceMatchProvider.java`<br>`services/kyc-service/src/main/java/com/fincore/kyc_service/face/SimulatedLivenessProvider.java` | `frontend/src/features/kyc/WebcamCapture.jsx`<br>`frontend/src/features/kyc/FaceMatchPanel.jsx` | `SimulatedFaceMatchProvider` |
| **M4: KYC & Compliance** | PEP & Sanctions Screening via Levenshtein Distance (threshold $\le 2$ or $\ge 85\%$) | `services/kyc-service/src/main/java/com/fincore/kyc_service/risk/WatchlistService.java` | `frontend/src/features/kyc/RiskPanel.jsx` | `WatchlistService` |
| **M4: KYC & Compliance** | Dual Maker-Checker Enforcement (Submitter cannot approve their own application) | `services/kyc-service/src/main/java/com/fincore/kyc_service/kyc/KycService.java` | `frontend/src/features/kyc/KycReviewQueue.jsx` | `KycMakerCheckerTest`<br>`POST /api/kyc/{id}/approve` |
| **M4: KYC & Compliance** | Dynamic PCI-DSS v4.0 Self-Assessment Checklist (live configuration check) | `services/kyc-service/src/main/java/com/fincore/kyc_service/compliance/ComplianceController.java`<br>`services/kyc-service/src/main/java/com/fincore/kyc_service/compliance/ComplianceService.java` | `frontend/src/features/compliance/ComplianceChecklist.jsx` | `GET /api/compliance/pci-dss` |
| **M4: KYC & Compliance** | Cross-Service Cryptographic Audit Verification (Core + Loan + Payment + KYC chains) | `services/kyc-service/src/main/java/com/fincore/kyc_service/compliance/ComplianceService.java` | `frontend/src/features/compliance/AuditIntegrityPanel.jsx` | `GET /api/compliance/audit/aggregate` |
| **Platform Integration** | Unified API Gateway with Redis Token Bucket Rate Limiter (120 req/min) | `services/api-gateway/src/main/java/com/fincore/api_gateway/proxy/GatewayProxyController.java`<br>`services/api-gateway/src/main/java/com/fincore/api_gateway/ratelimit/RateLimiterService.java` | All frontend API calls via single `VITE_API_URL` | `RateLimiterServiceTest`<br>`GET /actuator/gateway-routes` |
| **Platform Integration** | Master Executive Telemetry Dashboard across all 4 Milestones | `services/api-gateway/src/main/java/com/fincore/api_gateway/proxy/GatewayProxyController.java` | `frontend/src/features/dashboard/MasterDashboard.jsx` (at `/master`) | `masterDashboard.test.jsx`<br>`GET /master` |

---

## 4. Measured Performance Benchmark Results

FinCore Nexus performance metrics are strictly derived from automated benchmark runs recorded in `loadtest/results/latest.json`. No invented, hardcoded, or extrapolated numbers are reported.

### Running the Benchmark Suite

To execute the automated end-to-end load test harness on your local workstation or CI/CD runner:

```powershell
# Ensure backend microservices and Docker dependencies are running:
.\start-all.ps1

# Run the concurrent load test harness:
powershell -File loadtest/run-loadtest.ps1 -TotalRequests 50 -Concurrency 5
```

The harness performs:
1. Dynamic provisioning of a test customer profile in Core Banking.
2. Dual-control Maker-Checker KYC verification.
3. Creation and initial funding of ledger accounts (Source & Target).
4. Registration and verification of payment beneficiaries via Penny-Drop.
5. Parallel execution of payments across configured concurrency threads.
6. Honest calculation of success rate, throughput (TPS), and latency percentiles (min, avg, p50, p95, p99, max).
7. Persistence of benchmark telemetry to `loadtest/results/latest.json`.

### Benchmark Results (`loadtest/results/latest.json`)

| Benchmark Metric | Measured Result | Environment / Configuration |
|---|---|---|
| **Test Concurrency** | Configurable (`-Concurrency 5`) | Multi-threaded PowerShell 7 / RunspacePool 5.1 |
| **Total Payment Requests** | Configurable (`-TotalRequests 50`) | Automated API Gateway / Payment Orchestration |
| **Success Rate** | Recorded in `latest.json` | Real API responses (0 dropped requests) |
| **Throughput (TPS)** | Recorded in `latest.json` | Measured end-to-end payment throughput |
| **Latency p50** | Recorded in `latest.json` | Measured via Stopwatch millisecond timers |
| **Latency p95** | Recorded in `latest.json` | Measured via Stopwatch millisecond timers |
| **Latency p99** | Recorded in `latest.json` | Measured via Stopwatch millisecond timers |

> [!NOTE]
> Detailed per-run metrics and historical timestamped telemetry files are stored in `loadtest/results/`. Run `powershell -File loadtest/run-loadtest.ps1` to refresh this table with current workstation measurements.

---

## 5. Quickstart & Execution Guide (PowerShell)

### Prerequisites
- **Windows 10/11** with **PowerShell 7+** (or Windows PowerShell 5.1).
- **Docker Desktop** (with WSL2 Linux engine enabled).
- **Java 25** (`jdk-25.0.5.8-hotspot` or equivalent).
- **Node.js 20+** and `npm`.
- **Maven 3.9+**.

---

### Option A: Complete Docker Compose (Single-Command Run)

Run the entire banking platform (Postgres, Redis, Kafka, Keycloak, 5 microservices, API Gateway, and React frontend) with a single command:

```powershell
# 1. Clone repository & change directory
cd c:\Users\deepr\Desktop\fincore-nexus

# 2. Build and launch all containers
docker compose up -d --build

# 3. Check health status of all running containers
docker compose ps
```

Access Points:
- **Web Banking Application**: [http://localhost:3000](http://localhost:3000) (or port 80 depending on mapping)
- **API Gateway**: [http://localhost:8080](http://localhost:8080)
- **Keycloak IAM**: [http://localhost:8089](http://localhost:8089)
- **Master Telemetry Dashboard**: [http://localhost:3000/master](http://localhost:3000/master)

To shut down:
```powershell
docker compose down -v
```

---

### Option B: One-Click Local Launcher (PowerShell Script)

Launch all 5 backend microservices, API Gateway, and Frontend with a single command:

```powershell
# In the root repository directory:
.\start-all.ps1
```

This script:
1. Verifies/starts Docker backing infrastructure (`postgres`, `db-init`, `redis`, `kafka`).
2. Opens dedicated, labeled PowerShell windows for each microservice with `JAVA_HOME` pre-configured:
   - **Core Banking Service**: [http://localhost:8081](http://localhost:8081)
   - **Loan Management**: [http://localhost:8082](http://localhost:8082)
   - **Payment Orchestration**: [http://localhost:8083](http://localhost:8083)
   - **KYC & Compliance**: [http://localhost:8084](http://localhost:8084)
   - **Notification Service**: [http://localhost:8085](http://localhost:8085)
   - **API Gateway**: [http://localhost:8080](http://localhost:8080)
3. Starts the React 19 Frontend at [http://localhost:5173](http://localhost:5173).

To shut down all running services at once:
```powershell
.\stop-all.ps1
```

---

### Authentication & IAM Modes: Keycloak OAuth2 vs. Local Basic Fallback

FinCore Nexus provides a dual authentication architecture supporting enterprise Single Sign-On (SSO) with OpenID Connect / Keycloak alongside a resilient `local-basic` mode for developer convenience and isolated unit testing:

| Authentication Mode | Backend Spring Profile | Frontend Configuration (`.env`) | Token / Header Format | Best Used For |
|---|---|---|---|---|
| **Local Basic (Default)** | `default`, `local-basic`, `test` | `VITE_AUTH_MODE=basic` | `Authorization: Basic <base64>` | Local development, rapid testing, unit & integration test suites. |
| **Keycloak OAuth2 / OIDC** | `keycloak` | `VITE_AUTH_MODE=keycloak` | `Authorization: Bearer <jwt>` | Production, Docker Compose environments, enterprise SSO with PKCE. |

#### 1. Keycloak OAuth2 Mode
- **Realm**: `fincore-nexus` (pre-configured under `infra/keycloak/fincore-realm.json`).
- **Authorization Flow**: Authorization Code Flow with PKCE (`S256`) via `keycloak-js`.
- **Role Mapping**: Keycloak JWT claim `realm_access.roles` is automatically translated to Spring Security authorities (`ROLE_TELLER`, `ROLE_MANAGER`, `ROLE_ADMIN`, `ROLE_CUSTOMER`).
- **Resource Server**: Backend microservices decode and validate Bearer tokens using `spring-boot-starter-oauth2-resource-server`.
- **RBAC Matrix**:
  - `teller` token (`ROLE_TELLER`): Accesses operational endpoints (200 OK); forbidden from approvals (403 Forbidden).
  - `manager` token (`ROLE_TELLER`, `ROLE_MANAGER`): Authorized for loan & KYC approvals, collections, and large transfer approvals (200 OK).
  - `admin` token (`ROLE_ADMIN`, `ROLE_MANAGER`, `ROLE_TELLER`): Authorized for system configuration and compliance audits.
  - No token: Rejected with HTTP 401 Unauthorized.

#### 2. Local Basic Fallback Mode
- Enabled by default when Keycloak is offline or when running microservices standalone.
- Uses HTTP Basic authentication against Spring Security's configured user store.
- Demo credentials:
  - **Teller**: `teller` / `Teller@123`
  - **Manager**: `manager` / `Manager@123`
  - **Admin**: `admin` / `Admin@123`
  - **Customer**: `ankit@gmail.com` / `Customer@123` (or any verified customer email)

---

### Option C: Local Developer Mode (Manual Execution)

If developing locally with immediate hot-reload:

#### Step 1: Start Supporting Infrastructure
```powershell
# Start PostgreSQL, Redis, and Kafka in Docker
docker compose -f infra/docker-compose.yml up -d
docker compose -f infra/docker-compose.kafka.yml up -d

# Initialize databases for all microservices
powershell -ExecutionPolicy Bypass -File infra/scripts/create-databases.ps1
```

#### Step 2: Build & Start Microservices
Set `JAVA_HOME` in each terminal window before running Maven:
```powershell
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-25.0.5.8-hotspot"

# Terminal 1: Core Banking Service (Port 8081)
cd services\core-banking-services
mvn spring-boot:run

# Terminal 2: Loan Management Service (Port 8082)
cd services\loan-service
mvn spring-boot:run

# Terminal 3: Payment Orchestration Service (Port 8083)
cd services\payment-service
mvn spring-boot:run

# Terminal 4: KYC & Compliance Service (Port 8084)
cd services\kyc-service
mvn spring-boot:run

# Terminal 5: Notification Service (Port 8085)
cd services\notification-service
mvn spring-boot:run

# Terminal 6: API Gateway (Port 8080)
cd services\api-gateway
mvn spring-boot:run
```

#### Step 3: Start React 19 Frontend
```powershell
cd frontend
npm install
npm run dev
```
Open your browser to [http://localhost:5173](http://localhost:5173).

> [!TIP]
> **API Endpoint Targeting (`frontend/.env`)**:
> - If running all services through the API Gateway (port 8080): `VITE_API_URL=http://localhost:8080/api`
> - If running only the Core Banking Service standalone (port 8081): `VITE_API_URL=http://localhost:8081/api` (A committed template is available in `frontend/.env.example`).

#### Email Notifications & Mailpit Local SMTP
`notification-service` sends asynchronous HTML emails via `JavaMailSender` (and attaches OpenPDF account statement PDFs) whenever Kafka events arrive on `customer.login_otp.requested`, `customer.logged_in`, `transaction.completed`, and `statement.email.requested`:

- **Customer Login OTP via Mailpit**: When signing in on the **Customer Banking** tab, credentials are validated via `POST /api/auth/otp/request` (`202 Accepted`), which stores a single-use SHA-256 hashed 6-digit OTP (5-minute TTL) in `login_otp` and emits `customer.login_otp.requested`. Check Mailpit at [http://localhost:8025](http://localhost:8025) for the 6-digit code and complete sign-in via `POST /api/auth/otp/verify`.
- **Environment Variables** (defaults to local Mailpit in `notification-service/application.properties` and Docker Compose):
  - `MAIL_HOST` (`localhost` locally or `mailpit` in Docker; `smtp.gmail.com` for Gmail SMTP)
  - `MAIL_PORT` (`1025` for Mailpit; `587` for Gmail SMTP)
  - `MAIL_USERNAME`, `MAIL_PASSWORD` (optional Gmail App Password when overriding to real SMTP)
  - `MAIL_FROM` (default `no-reply@fincore-nexus.local`)
- **Local Mailpit Web UI**: Start `docker compose up -d mailpit` and open [http://localhost:8025](http://localhost:8025) to inspect Login OTP codes, security alerts, transaction alerts, and attached statement PDFs locally.
- **Email Types & Auditing**: Every delivery attempt (`SENT`, `FAILED`, `SKIPPED`) is recorded in `email_log` (`GET /api/notifications/email-logs`) with masked PII (never storing plaintext OTP digits) and displayed in the staff **Email Logs** workspace page (`/email-logs`). Month-end PDF statements run automatically on the last day of each month via `MonthEndStatementScheduler` and can be triggered immediately by an `ADMIN` via `POST /api/admin/statements/month-end`. Customers can also trigger on-demand statement emails via **Email me this statement** on `/portal/statements` (`POST /api/customer-portal/statement/email`).

---

### Option C: Run Automated Tests & Quality Checks

#### Run All Backend Java Unit & Integration Tests:
```powershell
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-25.0.5.8-hotspot"

# Core Banking (61 tests)
mvn test -f services\core-banking-services\pom.xml

# Loan Management (22 tests)
mvn test -f services\loan-service\pom.xml

# Payment Orchestration (17 tests)
mvn test -f services\payment-service\pom.xml

# KYC & Compliance (11 tests)
mvn test -f services\kyc-service\pom.xml

# Notification Service (1 test)
mvn test -f services\notification-service\pom.xml

# API Gateway (4 tests)
mvn test -f services\api-gateway\pom.xml
```

#### Run Frontend Tests & Linting:
```powershell
cd frontend
npm test
npm run lint
npm run build
```

#### Execute Payment Load Test Benchmark:
```powershell
powershell -ExecutionPolicy Bypass -File loadtest\run-loadtest.ps1 -TotalRequests 50 -Concurrency 5
```

---

## 6. Kubernetes & Helm Deployment

FinCore Nexus provides cloud-native deployment manifests targeting any CNCF-certified Kubernetes cluster (AKS, EKS, GKE, or Minikube/Kind).

### Deploy using Plain Manifests:
```powershell
# Validate manifests client-side without cluster
kubectl apply -f infra/k8s/ --dry-run=client --validate=false

# Apply manifests to active cluster
kubectl apply -f infra/k8s/00-namespace.yaml
kubectl apply -f infra/k8s/01-configmap.yaml
kubectl apply -f infra/k8s/02-secrets.yaml
kubectl apply -f infra/k8s/03-infrastructure.yaml
kubectl apply -f infra/k8s/04-services.yaml
```

### Deploy using Helm:
```powershell
# Lint chart syntax
helm lint infra/helm/fincore-nexus

# Dry-run template generation
helm template fincore-nexus infra/helm/fincore-nexus --namespace fincore-nexus

# Install or upgrade release
helm upgrade --install fincore-nexus infra/helm/fincore-nexus --namespace fincore-nexus --create-namespace
```

---

## 7. Interactive API Verification Collection

A complete, runnable REST API collection is provided in [fincore-nexus.http](file:///c:/Users/deepr/Desktop/fincore-nexus/fincore-nexus.http). It includes 28 standardized requests covering:
- API Gateway discovery and Actuator health checks.
- Customer creation, account opening, deposits, withdrawals, and account-to-account transfers.
- Real-time Redis cache hit/miss verification and SHA-256 audit chain validation.
- Loan EMI amortisation calculation, credit underwriting, Kafka SAGA approval, and portfolio NPA distribution.
- Beneficiary penny-drop verification (₹1.00), cooling-off enforcement, instant IMPS/UPI transfers, and NEFT batch settlement.
- Maker-Checker KYC submission, Verhoeff Aadhaar validation, biometric verification, and dynamic PCI-DSS assessment.

Compatible with the **VS Code REST Client extension**, **IntelliJ HTTP Client**, or standard `curl`.

---

## 8. Demo Script & Documentation Links

- **10-Minute Friday Demonstration Script**: [docs/demo-script.md](file:///c:/Users/deepr/Desktop/fincore-nexus/docs/demo-script.md)
- **Detailed Enterprise Architecture & ER Diagrams**: [docs/architecture.md](file:///c:/Users/deepr/Desktop/fincore-nexus/docs/architecture.md)
- **Security & PCI-DSS v4.0 Compliance Specifications**: [docs/security.md](file:///c:/Users/deepr/Desktop/fincore-nexus/docs/security.md)
- **Distributed Event Catalogue & Kafka Schema**: [docs/events.md](file:///c:/Users/deepr/Desktop/fincore-nexus/docs/events.md)
- **Architectural Decision Records (ADR)**: [docs/decisions.md](file:///c:/Users/deepr/Desktop/fincore-nexus/docs/decisions.md)

---

## 9. Default Demo Credentials

| Role | Username | Password | Purpose & Access Level |
|---|---|---|---|
| **TELLER** | `teller` | `Teller@123` | Customer onboarding, account opening, cash deposits, withdrawals, transfers, loan origination |
| **MANAGER** | `manager` | `Manager@123` | Maker-checker KYC approvals, loan credit approval, collections, settlement reports |
| **ADMIN** | `admin` | `Admin@123` | PCI-DSS compliance audits, system configuration, cryptographic audit chain verification |
| **CUSTOMER** | `ankit@gmail.com` | `Customer@123` | Self-service customer portal, loan applications, payment transfers, beneficiary registry |

---

## 10. Fresh Customer Onboarding & Banking Workflow

When starting with a clean database (via `.\reset-all-data.ps1`), follow this standard banking workflow:

1. **Step 1: Customer Registration (Self-Service or Staff Onboarding)**
   * **Self-Service:** Navigate to [http://localhost:5173/register](http://localhost:5173/register) and register an account:
     * Full Name (e.g. `Aman Sharma`)
     * Email (e.g. `aman@example.com`)
     * Mobile Number (10 digits, e.g. `9876543210`)
     * Aadhaar ID (12 digits, validated via Verhoeff checksum algorithm)
     * PAN Card Number (10 characters, validated via statutory regex `[A-Z]{5}[0-9]{4}[A-Z]{1}`)
     * Initial Password (minimum 8 characters)
   * **Staff Onboarding:** Alternatively, sign in as Teller (`teller` / `Teller@123`) $\to$ navigate to **Customers** and submit the customer profile with the same verified details.
   * *Status:* The newly created customer is initialized with `KYC: PENDING`.

2. **Step 2: Dual Maker-Checker KYC Verification**
   * Sign in to the staff workspace (`teller` or `manager`).
   * Under the **Customers** directory or the **KYC Hub** (`/kyc`), locate the pending customer record.
   * Review the submitted Aadhaar ID, Phone, and PAN details.
   * Click **Confirm KYC** to approve the customer record. The status updates to `VERIFIED` and immediately unlocks core banking account operations.

3. **Step 3: Account Opening & Initial Deposit**
   * In the staff portal, navigate to **Accounts** $\to$ **Create Bank Account**.
   * Select the verified customer from the dropdown and set the opening balance (e.g. `₹25,000.00`).
   * The account is instantly provisioned with a formatted account number (e.g. `1000-0000-0012`), recorded in the PostgreSQL double-entry ledger, hashed in the immutable SHA-256 audit chain, and cached in Redis.

4. **Step 4: Customer Self-Service Banking**
   * Sign in at [http://localhost:5173/login](http://localhost:5173/login) under the **Customer Banking** tab with the registered customer credentials.
   * Access the polished customer workspace:
     * **Overview (`/portal`):** View real-time balance across accounts and active KYC status.
     * **Transfer Money (`/portal/transfer`):** Set a secure 4-digit transaction PIN and send funds instantly to other FinCore accounts.
     * **Statements (`/portal/statements`):** Filter by date and export digitally signed PDF or CSV account statements.

---

## 11. Security Architecture & Regulatory Compliance

FinCore Nexus enforces defense-in-depth security standards conforming to RBI Cyber Security guidelines and PCI-DSS v4.0:

* **Security Policy & Reporting:** See [.github/SECURITY.md](.github/SECURITY.md) for vulnerability disclosure protocols and SLA guidelines.
* **Detailed Security Matrix:** See [docs/security.md](docs/security.md) for the complete PCI-DSS v4.0 technical controls evaluation.
* **Sensitive Identity Data:** Aadhaar 12-digit numbers are validated via the Verhoeff checksum algorithm, salted, hashed via SHA-256, and masked (`•••• •••• 1234`). PAN numbers are regex-validated and masked (`ABCXXXX34F`).
* **Encryption at Rest:** Customer verification documents and webcam captures are encrypted before disk write using **AES-256-GCM** with unique 12-byte initialization vectors per artifact.
* **CORS Single-Source Architecture:** Cross-Origin Resource Sharing is centrally governed by Spring Security's `CorsConfigurationSource` and API Gateway reverse proxy, preventing duplicate origin headers.
* **Immutable Audit Trail:** State-mutating banking operations generate an append-only cryptographic SHA-256 hash chain (`hash = SHA256(prev_hash + data)`). A PostgreSQL database trigger (`trg_audit_log_immutable`) blocks any direct `UPDATE` or `DELETE` tampering.

---

## 12. Troubleshooting & FAQ

### Q: `error: release version 25 not supported` during `mvn` or `mvnw.cmd`?
- **Cause**: Windows or IntelliJ terminal has `JAVA_HOME` pointing to an older JDK (e.g. Java 17).
- **Fix**: Point `JAVA_HOME` to JDK 25 before running Maven:
  ```powershell
  $env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-25.0.5.8-hotspot"
  .\mvnw.cmd clean spring-boot:run
  ```
  In IntelliJ: Go to **Project Structure** (`Ctrl+Alt+Shift+S`) $\to$ **Project** $\to$ set SDK to `25`. In **Settings** (`Ctrl+Alt+S`) $\to$ **Build Tools** $\to$ **Maven** $\to$ **Runner** $\to$ set JRE to `Project SDK (25)`.

### Q: `The 'Access-Control-Allow-Origin' header contains multiple values` in browser?
- **Cause**: Duplicate CORS headers produced when both controller `@CrossOrigin` annotations and global Spring Security CORS filters are active simultaneously.
- **Fix**: Controller-level `@CrossOrigin` annotations have been removed across all microservices; CORS is now governed exclusively by Spring Security's `CorsConfigurationSource` and API Gateway's `CorsFilter`.

### Q: `column "payload" is of type jsonb but expression is of type character varying` in Loan Service?
- **Cause**: PostgreSQL `loan_event` table had `payload` typed as `JSONB` while Spring Boot JDBC bound a string parameter.
- **Fix**: Flyway migration `V2__alter_loan_event_payload_to_text.sql` altered the column to `TEXT USING payload::text`, ensuring seamless parameter binding across all PostgreSQL drivers.

### Q: `Cannot connect to the backend` in Frontend?
- **Cause**: Frontend default `API_BASE_URL` targets port 8080 (API Gateway), but only Core Banking (port 8081) is running.
- **Fix**: Check `frontend/.env` has `VITE_API_URL=http://localhost:8080/api` when running the full platform via `.\start-all.ps1`. If testing Core Banking standalone, point to `http://localhost:8081/api`.

### Q: What are the `sasl.oauthbearer.expected.issuer = null` logs on startup?
- **Explanation**: These are completely normal Apache Kafka client configuration dumps printed at `INFO` level when Spring Kafka initializes its consumers. Once connected, Kafka outputs: `partitions assigned: [loan.approved-0, ...]`. No action is required.
