<p align="center">
  <img src="hackathon%20Resources/Starter_logo.svg" alt="Dellivery NDR Rescue Logo" />
</p>

## Dellivery NDR Rescue

Multilingual, policy-safe Cash-on-Delivery **NDR** rescue modular monolith (**Java 21 + Spring Boot 3.4.3**) with a **Next.js 15** Ops Console, Live Agent queue, dedicated Analytics tab, and text-only customer chat simulator.

## Golden Rule (ADR 0001)

- **Dual Gemini AI** (`gemini-decision-2` + `gemini-3.5-flash-lite`) understands and recommends.
- **Deterministic Java** owns every safety gate, policy validator, confirmation gate, and exact USD token cost calculation.
- **Dellivery TMS** executes the actual Shipment operation on the existing AWB.

## Live Deployment

- **Frontend (Vercel):** [https://ndr-rp.vercel.app](https://ndr-rp.vercel.app)
- **Backend API (Render Docker):** [https://ndr-rp.onrender.com](https://ndr-rp.onrender.com) ([`/actuator/health`](https://ndr-rp.onrender.com/actuator/health), [`/v1/health`](https://ndr-rp.onrender.com/v1/health))
- **Local Development Guide:** [`docs/installation.md`](docs/installation.md)
- **Deployment Guide:** [`docs/deployment.md`](docs/deployment.md)

## Architecture

See **[`ARCHITECTURE.md`](ARCHITECTURE.md)** for full system, safety-pipeline, and data-model diagrams, the 12-table PostgreSQL data model, 4 Redis key patterns, exact API endpoints, and trade-offs (ADRs `0001`–`0007`).

![Dellivery NDR Rescue Architecture Map](graphify-out/graph.svg)

Explore the generated knowledge graph:

- Interactive explorer: [`graphify-out/graph.html`](graphify-out/graph.html)
- Audit report: [`graphify-out/GRAPH_REPORT.md`](graphify-out/GRAPH_REPORT.md)

## Layout

- `backend/` — Spring Boot 3.4.3 modular monolith (`mvnw.cmd`, PostgreSQL + canonical `schema.sql`, Redis scratchpad via `StringRedisTemplate` with `ndr:<entity>:<id>` keys and TTLs, Resilience4j, OpenAPI).
- `frontend/` — Next.js 15 (JS, Tailwind CSS, shadcn/ui, Recharts, Lucide React) Ops Console (`Dashboard`, `Live Agent`, `Shipments`, `Analytics`, `Chat Simulator`, `Settings`). Visual tokens in [`DESIGN.md`](DESIGN.md).
- `docker-compose.yml` — Ephemeral local `redis/redis-stack` (`6379` Redis + `8001` RedisInsight UI, no persistent volume).
- `render.yaml` — Render Docker blueprint for the backend.
- `docs/` — Context summary, ADRs `0001`–`0007`, discovery doc, deployment guide, test log, AI usage log.

## Quick Start

For full step-by-step local setup (PostgreSQL + `pgmq`, Redis Stack, backend, frontend, and troubleshooting), see **[`docs/installation.md`](docs/installation.md)**.

### 1. Environment Variables (`.env.example`)

Copy [`.env.example`](.env.example) and fill in your values (never commit real secrets).

- **Frontend:** `NEXT_PUBLIC_API_BASE_URL` (e.g. `http://localhost:8080` or your Render URL).
- **Backend:** Set via environment variables or gitignored `backend/src/main/resources/application-local.properties`:
  `PORT`, `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `REDIS_URL`, `APP_REDIS_ENABLED`, `TMS_BASE_URL`, `TMS_API_KEY`, `WEBHOOK_PUBLIC_URL`, `TMS_WEBHOOK_SECRET`, `CORS_ALLOWED_ORIGINS`, `ADMIN_TOKEN_SECRET`, `GEMINI_API_KEY`, `GEMINI_DECISION_MODEL`, `GEMINI_GENERATIVE_MODEL`, `USD_TO_INR`.

### 2. Local Redis Stack (Development Only)

```powershell
docker compose up -d
```

- Redis server: `redis://localhost:6379`
- RedisInsight UI: http://localhost:8001
- Production uses **Redis Cloud** via `REDIS_URL` with the exact same `StringRedisTemplate` code path.

### 3. Backend

#### Local PostgreSQL: Install `pgmq` Extension (One-Time)

Clone `pgmq` into the gitignored `backend/pgmq/` folder and apply `pgmq-extension/sql/pgmq.sql` to your local database (replace `<password>` with your local Postgres password — never commit real credentials):

```powershell
git clone https://github.com/pgmq/pgmq.git backend/pgmq
psql "postgresql://postgres:<password>@localhost:5432/ndr_rescue" -f backend/pgmq/pgmq-extension/sql/pgmq.sql
```

On Supabase production, enable the `pgmq` extension in the SQL Editor (`CREATE EXTENSION IF NOT EXISTS pgmq;`) before applying `schema.sql`. See [`docs/deployment.md`](docs/deployment.md).

Apply [`backend/src/main/resources/schema.sql`](backend/src/main/resources/schema.sql) to PostgreSQL (local dev or Supabase prod), then run:

```powershell
cd backend
.\mvnw.cmd test
.\mvnw.cmd spring-boot:run
```

Production runs via Docker on Render with `app.tms.polling.enabled=false` and `spring.jpa.hibernate.ddl-auto=validate`.

### 4. Frontend

```powershell
cd frontend
npm install
npm run dev
```

Open http://localhost:3000.

## Test Logins (Demo / Sandbox Only)

Seeded idempotently in [`backend/src/main/resources/schema.sql`](backend/src/main/resources/schema.sql) (`ops_users` table) and prefilled on the login screen for hackathon judges:

| Role           | Email                  | Password          |
| -------------- | ---------------------- | ----------------- |
| Demo Ops Admin | `admin@dellivery.demo` | `demo-admin-2026` |

## Feature Status

| Feature                                                                                 | Status       | Notes                                                                                                  |
| --------------------------------------------------------------------------------------- | ------------ | ------------------------------------------------------------------------------------------------------ |
| Webhook intake (`POST /v1/webhooks/ndr`) & durable `ndr_queue`                          | Done         | Returns `202 Accepted`, virtual-thread workers (`FOR UPDATE SKIP LOCKED`), batch dedup (`enqueueBatch`) |
| Native SQL analytics, `UNION` filters & composite indexes                               | Done         | Zero `findAll()` on `messages`/`shipments`/`outcomes`/`ai_usage_logs`; 5 composite indexes in `schema.sql` |
| Deterministic safety gates (`STOP`, text-only, `attempt_no > 5` auto-RTO, PII firewall) | Done         | Zero AI calls on deterministic fast-paths; `STOP` beats Human Takeover                                 |
| Dual Gemini AI (`gemini-decision-2` + `gemini-3.5-flash-lite`)                          | Done         | Bounded 12-msg redacted window, `needs_generative_reply` gate, offline fallback                        |
| Multilingual support (`en`, `hi`, `ta`, Hinglish)                                       | Done         | Model-driven language switch + localized starter/closing templates                                     |
| Reattempt IST/Sunday check & pincode serviceability gate                                | Done         | Checks `GET /v1/pincodes/{pincode}` before address writes; confirmation gate                           |
| Exact token-based USD cost ledger (`ai_usage_logs`)                                     | Done         | `numeric(12,8)` USD storage + configurable `USD_TO_INR`                                                |
| Ops Console, Live Agent, Analytics, Chat Simulator, Settings                            | Done         | Next.js 15, Recharts, monochrome hairline UI, no "Talk to human" button                                |
| Human Takeover & persistent NDR Intake Pause                                            | Done         | Backed by `conversations.human_takeover` and `queue_control` table                                     |
| SLA reminder & escalation scheduler                                                     | Done         | Default `4h` reminder → `12h` escalate (configurable)                                                  |
| Offline 300-conversation eval script (`eval/run_eval.py`)                               | Removed      | Recorded results preserved in [`docs/test-log.md`](docs/test-log.md); script removed in config cleanup |
| Voice calling fallback                                                                  | Out of Scope | Listed as stretch goal only                                                                            |

## AI Usage Log

Every live Gemini call persists raw token counts and exact USD cost (`numeric(12,8)`) in the PostgreSQL `ai_usage_logs` table (offline fallback records `fallback_mode=true`, `cost_usd=0.00000000`). See **[`docs/ai-usage-log.md`](docs/ai-usage-log.md)** for full model pricing rates and formulas:

- **System One (`gemini-decision-2`):** `$0.10 / 1M` input tokens (`0` output) — `(shared_input_tokens + question_tokens) * r_dec / 1_000_000`
- **System Two (`gemini-3.5-flash-lite`):** `$0.30 / 1M` input, `$0.03 / 1M` cached input, `$2.50 / 1M` output+thinking — `((prompt - cached) * r_in + cached * r_cached + (output + thinking) * r_out) / 1_000_000`

## Safety & Policy Highlights

- Strict evaluation order: already `OPTED_OUT` → non-text (`"Please reply in text"`, 0 AI) → explicit `STOP` (0 AI, beats Human Takeover) → `attempt_no > 5` auto-RTO (`AUTO-RTO-MAX-ATTEMPTS-{awb}`, 0 AI) → Human Takeover pause → PII redaction → System One classifier → Java validators & confirmation gate → System Two reply (only when `needs_generative_reply`).
- No "Talk to human" button in customer chat.
