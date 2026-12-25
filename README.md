# Dellivery NDR Rescue

Multilingual, policy-safe Cash-on-Delivery **NDR** rescue modular monolith (**Java 21 + Spring Boot 3.4**) with a **Next.js** Ops Console, dedicated Analytics tab, Admin Demo Panel, and text-only WhatsApp-style customer simulator.

## Golden Rule (ADR 0001)
- **Dual Gemini AI** (`gemini-decision-2` + `gemini-3.5-flash-lite`) understands and recommends.
- **Deterministic Java** owns every safety gate, policy validator, confirmation gate, and cost calculation.
- **Dellivery TMS** executes the actual Shipment operation on the existing AWB.

## Architecture Map

![Dellivery NDR Rescue Architecture Map](graphify-out/graph.svg)

Explore the generated knowledge graph:
- Interactive explorer: [`graphify-out/graph.html`](graphify-out/graph.html)
- Audit report (god nodes & communities): [`graphify-out/GRAPH_REPORT.md`](graphify-out/GRAPH_REPORT.md)
- Raw graph data: [`graphify-out/graph.json`](graphify-out/graph.json)

## Layout
- `backend/` — Spring Boot 3.4.3 modular monolith (`mvnw.cmd`, PostgreSQL + canonical `schema.sql`, Redis scratchpad using `StringRedisTemplate` with `ndr:<entity>:<id>` keys and mandatory TTLs, Resilience4j, OpenAPI).
- `frontend/` — Next.js 15 (JS, Tailwind CSS, Lucide React) modular Ops Console (`Dashboard`, `Analytics`, `Shipments`, `Chat Simulator`, `Demo Panel`). Visual tokens documented in [`DESIGN.md`](DESIGN.md).
- `eval/run_eval.py` — Stratified 300-conversation evaluation harness (240 dev / 60 holdout across `en`, `hi`, `hinglish`, `ta`).
- `docker-compose.yml` — Ephemeral local `redis/redis-stack` (`6379` Redis + `8001` RedisInsight UI, no persistent volume, no PostgreSQL container).
- `docs/` — Context summary, ADRs `0001`–`0003`, discovery doc, architecture overview, test log, AI usage log.

## Quick Start

### 1. Local Redis Stack (Development Only)
Start an ephemeral local `redis/redis-stack` instance (clean slate on every restart, no PostgreSQL container):
```powershell
docker compose up -d
```
- Redis server: `redis://localhost:6379` (default for `dev` profile in `application-dev.properties` and `.env.example`)
- RedisInsight UI: http://localhost:8001
- Production (`SPRING_PROFILES_ACTIVE=prod`) continues to require **Redis Cloud** via `REDIS_URL`. Both environments use the exact same `StringRedisTemplate` code path (`ndr:<entity>:<id>` prefixes, mandatory TTLs, `SCAN` never `KEYS`).

> **Workstation note:** `docker` CLI is not installed on the current workstation where these artifacts were generated. Install Docker Desktop (or Colima/Podman) locally to run `docker compose up -d`, or point `REDIS_URL` in `.env` at your Redis Cloud database.

### 2. Backend
```powershell
cd backend
.\mvnw.cmd test
.\mvnw.cmd spring-boot:run
```
Apply `backend/src/main/resources/schema.sql` directly to PostgreSQL (local dev or Supabase prod). Production runs with `SPRING_PROFILES_ACTIVE=prod` (`app.tms.polling.enabled=false`, `ddl-auto=validate`).

### 3. Frontend
```powershell
cd frontend
npm install
npm run dev
```
Open http://localhost:3000. Demo admin login is prefilled from `NEXT_PUBLIC_DEMO_ADMIN_EMAIL` / `NEXT_PUBLIC_DEMO_ADMIN_PASSWORD`.

### 4. Evaluation Harness (Offline Deterministic, \$0.00)
```powershell
python eval/run_eval.py
```

## Safety & Policy Highlights
- Strict evaluation order: already `OPTED_OUT` → non-text (`"Please reply in text"`, 0 AI) → explicit `STOP` (0 AI, beats Human Takeover) → `attempt_no > 5` auto-RTO (`AUTO-RTO-MAX-ATTEMPTS-{awb}`, 0 AI) → PII redaction → System One classifier → Java validators & confirmation gate → System Two reply.
- Exact token-based USD cost ledger (`ai_usage_logs`, `numeric(12, 8)`), zero mock prices.
- No "Talk to human" button in customer chat.
