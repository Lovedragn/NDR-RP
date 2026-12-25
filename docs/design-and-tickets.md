# Dellivery NDR Rescue — 2-Day Sprint Plan & Ticket Backlog

> Deadline: **December 27, 2026, 11:59 PM IST**. Every ticket includes concrete acceptance criteria aligned with [context-summary.md](context-summary.md).

---

## Day 1 — Backend Foundation, Memory, Safety Gates & Dual AI

### Track A: Backend & TMS Integration
- **[P0] BE-01: Spring Boot 3.x + Maven Wrapper + Profiles**
  - Scaffold `backend/` with Java 21, `mvnw.cmd`, `application.properties`, `application-dev.properties`, `application-prod.properties`.
  - Include Spring Web, Spring Data JPA, Spring RestClient, Spring Data Redis, Resilience4j, JUnit 5, Mockito, Springdoc OpenAPI.
  - **AC:** `mvnw.cmd test` passes; `dev` enables optional manual/local polling, `prod` forces `app.tms.polling.enabled=false` (webhook-only).
- **[P0] BE-02: Resilient TMS Client & Idempotency**
  - Implement `TmsClient` covering all 10 Dellivery TMS endpoints with `Authorization: Bearer ${TMS_API_KEY}` and `Idempotency-Key` persistence in `idempotency_records`.
  - Respect 30 req/min rate limit (Redis bucket + local fallback), honor `429 Retry-After` cooldowns, retry transient `5xx` with exponential backoff.
  - **AC:** Retrying a logical operation reuses the exact same `Idempotency-Key`; 404 on `/shipments/{awb}` never crashes ingestion.
- **[P0] BE-03: Webhook Ingestion & Admin Demo Controls**
  - `POST /v1/webhooks/ndr` endpoint deduplicating `ndr.created` per AWB via Redis lock + DB unique check.
  - Admin Demo endpoints calling `POST /v1/sandbox/ndr` and triggering simulated inbound messages.
  - **AC:** Production runs strictly on webhook; Admin Panel Demo Mode works independently on Vercel + Render.

### Track B: Database, Redis & Admin Auth
- **[P0] DB-01: Canonical PostgreSQL Schema (No Flyway)**
  - Create `backend/src/main/resources/schema.sql` with 8 tables: `shipments`, `conversations`, `messages` (PII-masked), `shipment_events`, `rescue_outcomes`, `idempotency_records` (unique `idempotency_key`), `brand_configs`, `ai_usage_logs` (`numeric(12, 8)` USD cost).
  - Seed real TMS brands (Wakefit, boAt, Mamaearth, Plum, Sugar Cosmetics, Bewakoof, Lenskart Lite, Bombay Shaving Co, Snitch, The Souled Store, `DEFAULT`).
  - **AC:** Zero Flyway dependencies; schema applies cleanly to local Postgres and Supabase Postgres; `ddl-auto=validate` passes.
- **[P0] DB-02: Mandatory Redis Cloud Scratchpad**
  - Wire `REDIS_URL` (same Redis Cloud `ndr-rp` DB for dev & prod).
  - Keys use `ndr:<entity>:<id>` with mandatory TTLs: `ndr:conv:<awb>` (redacted turns, 30m), `ndr:lock:<awb>` (dedup lock, 60s), `ndr:rl:tms` (30 req/min counter), `ndr:cooldown:tms` (`Retry-After`).
  - **AC:** Cache miss falls back cleanly to PostgreSQL; zero `KEYS` calls; zero customer PII cached unredacted.
- **[P1] AUTH-01: Hackathon Admin Login**
  - Lightweight session/JWT auth with test admin email & password loaded from `application.properties` / env.
  - **AC:** Ops Console login page prefills test credentials for hackathon demo; unauthenticated calls to admin endpoints return `401`.

### Track C: Deterministic Safety Gates & Policy Engine
- **[P0] SAFE-01: `StopDetectionService` & `attempt_no > 5` Auto-RTO**
  - Explicit `STOP` → immediate `OPTED_OUT`, `POST /v1/shipments/{awb}/opt-out`, permanent outbound block (0 AI calls). Combined refusal + `STOP` → run opt-out FIRST, log refusal intent on timeline.
  - `attempt_no > 5` (configurable `app.ndr.max-attempts=5`) → auto-RTO with `Idempotency-Key: AUTO-RTO-MAX-ATTEMPTS-{awb}`, 0 AI calls, zero messages if already `OPTED_OUT`.
  - **AC:** Unit tests verify 0 AI calls on both fast-paths and idempotent retries.
- **[P0] SAFE-02: Text-Only Gate & `PiiProtectionService`**
  - Any non-text customer message/attachment → immediate Java reply `"Please reply in text"` (0 AI tokens, never sent to Gemini).
  - Redact phone numbers, raw street addresses, and sensitive identifiers before AI calls and logs.
  - **AC:** Unit tests confirm zero raw phone/address substrings reach AI payload or masked `messages` table.
- **[P0] SAFE-03: Policy Validators, Language Resolver & 8 Templates**
  - `preferred_language` normalizer (`en`/`hi`/`ta`, null/unknown → `en`) + Hinglish persistence.
  - IST date validator (`today` to `+3d`, no Sundays) + slot (`morning|afternoon|evening`).
  - Pincode serviceability check (`GET /v1/pincodes/{pincode}`) **before** `/address` write.
  - Explicit `WAITING_FOR_CONFIRMATION` gate before `reattempt`, `address`, `payment-mode`, `rto`.
  - 8 deterministic starter/closing templates (`reason_code × courier_remark`).
- **[P1] SAFE-04: No-Response SLA Scheduler**
  - Java scheduler: initial message → wait `4h` → 1 reminder → wait `12h` → `ESCALATED` (configurable in `application.properties`, fast demo profile supported).
  - **AC:** 0 AI tokens spent while waiting; respects `OPTED_OUT` and human takeover pause.

### Track D: Dual AI Layer & Real Token Pricing
- **[P0] AI-01: `GeminiDecisionService` (`gemini-decision-2`)**
  - Interface + RestClient implementation + deterministic mock fallback when API key missing.
  - Compute exact USD cost from `(shared_input_tokens + sum(question_tokens)) * rate / 1_000_000` (configurable in `application.properties`, default `$0.10/1M`).
  - Persist row in `ai_usage_logs`.
- **[P0] AI-02: `GeminiConversationService` (`gemini-3.5-flash-lite`)**
  - Interface + RestClient implementation (no `temperature`/`top-K`/`top-P`, never end on model turn) + deterministic fallback.
  - Compute exact USD cost from `((prompt - cached) * 0.30 + cached * 0.03 + (output + thinking) * 2.50) / 1_000_000` (all rates configurable in `application.properties`).
  - Persist row in `ai_usage_logs`.

---

## Day 2 — Next.js Frontend, Evaluation Harness & Final Submission

### Track E: Frontend (`frontend/` — Next.js JS, Tailwind, shadcn/ui)
- **[P0] FE-01: Admin Login Page**
  - Prefilled test admin email/password fields from public demo config for frictionless judge sign-in.
- **[P0] FE-02: Customer WhatsApp-Style Chat Simulator**
  - Language-matched replies, explicit confirmation buttons/prompts, structured Address Change form (`line1`, `landmark`, `city`, `pincode`) checking pincode serviceability first.
  - Non-text input returns `"Please reply in text"`.
  - **NO "Talk to human" button** anywhere in customer chat.
- **[P0] FE-03: Ops Console & Admin Demo Panel**
  - Dashboard KPIs (real token-based USD/INR cost per rescue from `ai_usage_logs` — zero mock prices).
  - Filterable Shipments table (brand, reason, status, language, date).
  - Conversation View (masked messages, AI classification badge, state, timeline, **Human Takeover** toggle to pause AI & send manual replies).
  - Admin Demo Panel (trigger sandbox NDR via `/v1/sandbox/ndr`, step SLA timer for live demo).
  - Analytics page (brand RTO trends, reason/language distribution, exact cost per rescue).

### Track F: Evaluation, Architecture Map & Deliverables
- **[P1] EVAL-01: 300-Conversation Evaluation Harness**
  - Stratified 240 dev / 60 holdout across `en`, `hi`, `hinglish`, `ta`.
  - Reports Decision accuracy, escalation recall, wrong-write rate, `STOP` compliance, and real token cost per rescue.
- **[P1] DOC-01: Graphify Map & Submission Pack**
  - Run `graphify` architecture map, write Discovery doc (≤2 pages), `README.md`, `.env.example`, test log, AI usage log, test logins.
  - Verify zero secrets staged (`git status` / grep), push cleanly to feature branch.
