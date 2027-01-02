# Local Development Installation Guide

Step-by-step setup for running **Dellivery NDR Rescue** locally (PostgreSQL + `pgmq`, Redis Stack, Spring Boot 3.4.3 backend, and Next.js frontend).

> For production deployment (Supabase + Render + Vercel), see [`docs/deployment.md`](deployment.md).

---

## 1. Prerequisites

| Tool               | Version           | Purpose                                                  |
| ------------------ | ----------------- | -------------------------------------------------------- |
| **Java (JDK)**     | 21                | Spring Boot backend (`backend/`)                         |
| **Node.js & npm**  | 20+ (LTS)         | Next.js Ops Console (`frontend/`)                        |
| **PostgreSQL**     | 16 or 17          | Primary DB + `pgmq` queue                                |
| **Docker Desktop** | Latest            | Local `redis/redis-stack` (`6379` + RedisInsight `8001`) |
| **Git**            | Any               | Cloning repo and `pgmq` SQL                              |
| **Maven**          | 3.9+ _(optional)_ | Included wrapper `backend/mvnw.cmd` works out of the box |

---

## 2. Clone the Repository

```powershell
git clone https://github.com/Lovedragn/NDR-RP.git
cd NDR-RP
```

---

## 3. Start Local Redis Stack

The repo includes an ephemeral `docker-compose.yml` running `redis/redis-stack`:

```powershell
docker compose up -d
```

- **Redis URL:** `redis://localhost:6379`
- **RedisInsight UI:** http://localhost:8001

---

## 4. Set Up Local PostgreSQL + `pgmq`

### 4.1 Create the Database

Create a local database named `ndr_rescue`:

```powershell
psql -U postgres -h localhost -p 5432 -c "CREATE DATABASE ndr_rescue;"
```

### 4.2 Install the `pgmq` Extension (One-Time)

Clone `pgmq` into the gitignored `backend/pgmq/` directory and apply the SQL extension script:

```powershell
git clone https://github.com/pgmq/pgmq.git
cd pgmq
& "C:\Program Files\PostgreSQL\18\bin\psql.exe" -f "D:\Coding\Hackathon\NDR-RP\backend\pgmq\pgmq-extension\sql\pgmq.sql" postgres://postgres:<password><@localhost:5432/<datbase_name>
```

_(Never commit real passwords or `backend/pgmq/`.)_

### 4.3 Apply Canonical Schema

Apply [`backend/src/main/resources/schema.sql`](../backend/src/main/resources/schema.sql). This creates all lookup/operational tables, seeds reference rows (`languages`, `ndr_reasons`, `queue_control`, demo `ops_users`), creates `public.ndr_event_log` with `idx_ndr_event_log_awb`, and creates the single `pgmq` queue `ndr_events`.

```powershell
psql "postgresql://postgres:<password>@localhost:5432/ndr_rescue" -f backend/src/main/resources/schema.sql
```

### 4.4 Verify Database Setup

Run the verification script in [`docs/supabase-verify.sql`](supabase-verify.sql), or check quickly with `psql`:

```powershell
psql "postgresql://postgres:<password>@localhost:5432/ndr_rescue" -c "SELECT queue_name FROM pgmq.meta ORDER BY queue_name;"
psql "postgresql://postgres:<password>@localhost:5432/ndr_rescue" -c "\d public.ndr_event_log"
```

Expected:

- Only one queue: `ndr_events` (no `ndr_events_dlq`).
- Table `public.ndr_event_log` exists with columns `event_key`, `awb_number`, `attempt_number`, `customer_id`, `status`, `created_at`, `updated_at` and index `idx_ndr_event_log_awb`.

---

## 5. Configure & Run the Backend

### 5.1 Local Config File

Create the gitignored `backend/src/main/resources/application-local.properties` (or pass the same values as environment variables):

```properties
server.port=8080

# PostgreSQL
spring.datasource.url=jdbc:postgresql://localhost:5432/ndr_rescue
spring.datasource.username=postgres
spring.datasource.password=<password>
spring.jpa.hibernate.ddl-auto=validate

# Redis
spring.data.redis.url=redis://localhost:6379
app.redis.enabled=true

# Dellivery TMS (sandbox / local)
app.tms.base-url=https://d2fx6o52qv8n2b.cloudfront.net
app.tms.api-key=<your-tms-api-key>
app.tms.webhook-public-url=http://localhost:8080/v1/webhooks/ndr
app.tms.webhook-secret=<your-webhook-secret>
app.tms.polling.enabled=false

# Queue (single ndr_events queue, consumer dedup via ndr_event_log)
app.queue.worker-threads=2
app.queue.workers-enabled=true
app.queue.poll-interval-ms=500
app.queue.max-retries=5
app.queue.visibility-timeout-seconds=30
app.queue.name=ndr_events

# NDR Policy & CORS
app.ndr.max-attempts=5
app.ndr.cors-allowed-origins=http://localhost:3000

# Admin Auth
app.admin.token-secret=<random-local-secret>

# Gemini AI (leave api-key blank for offline fallback mode)
app.ai.api-key=<your-gemini-api-key>
app.ai.decision-model=gemini-decision-2
app.ai.generative-model=gemini-3.5-flash-lite
app.pricing.usd-to-inr=85.00
```

> Key distinction (ADR-0008): `app.queue.max-retries` (`5`) bounds queue delivery retries (`read_ct`) on worker crashes/timeouts; `app.ndr.max-attempts` (`5`) counts courier delivery attempts before deterministic auto-RTO.

### 5.2 Run Tests

Tests use in-memory H2 + `InMemoryPgmqClient` (`test` profile) — no external DB or Redis needed:

```powershell
cd backend
.\mvnw.cmd test
```

### 5.3 Start the Backend

```powershell
cd backend
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"
```

Verify:

- Health: http://localhost:8080/actuator/health → `{"status":"UP","groups":["liveness","readiness"]}`
- Swagger UI: http://localhost:8080/swagger-ui.html

---

## 6. Configure & Run the Frontend

### 6.1 Environment Variables

Copy [`.env.example`](../.env.example) to `frontend/.env.local`:

```powershell
Copy-Item .env.example frontend/.env.local
```

Default values for local dev:

```env
NEXT_PUBLIC_API_BASE_URL=http://localhost:8080
NEXT_PUBLIC_LIVE_QUEUE_POLL_INTERVAL_MS=1500
NEXT_PUBLIC_OPS_POLL_INTERVAL_MS=5000
```

### 6.2 Install & Start

```powershell
cd frontend
npm install
npm run dev
```

Open http://localhost:3000.

### 6.3 Demo Login

Seeded idempotently by `schema.sql` (`ops_users`):

| Role           | Email                  | Password          |
| -------------- | ---------------------- | ----------------- |
| Demo Ops Admin | `admin@dellivery.demo` | `demo-admin-2026` |

---

## 7. Quick Verification Flow

1. Open http://localhost:3000 and sign in with the demo admin account.
2. Go to **Live Agent** and click **Sync TMS feed** (requires valid `app.tms.api-key`) or POST a sample payload to `POST http://localhost:8080/v1/webhooks/ndr`.
3. Confirm queue counters update (`QUEUED` from `pgmq.q_ndr_events`; `PROCESSING`/`COMPLETED`/`FAILED` from `public.ndr_event_log`).
4. Confirm duplicate `(awb_number, attempt_number)` payloads are skipped cleanly by the consumer and deleted from `ndr_events`.

---

## 8. Troubleshooting

| Symptom                                            | Fix                                                                                                                                     |
| -------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------- |
| `schema validation: missing table [ndr_event_log]` | Re-run [`backend/src/main/resources/schema.sql`](../backend/src/main/resources/schema.sql) against your local DB (`ddl-auto=validate`). |
| `function pgmq.create(text) does not exist`        | Run the `pgmq-extension/sql/pgmq.sql` step in Section 4.2 before `schema.sql`.                                                          |
| `Connection refused: localhost:6379`               | Start Redis Stack with `docker compose up -d`, or set `app.redis.enabled=false` temporarily.                                            |
| Manual sync returns `503` mentioning `TMS_API_KEY` | Set a valid `app.tms.api-key` and restart the backend.                                                                                  |
| Browser CORS error calling `:8080`                 | Confirm `app.ndr.cors-allowed-origins` includes `http://localhost:3000`.                                                                |
| Frontend points at wrong API URL                   | Update `NEXT_PUBLIC_API_BASE_URL` in `frontend/.env.local` and restart `npm run dev`.                                                   |
