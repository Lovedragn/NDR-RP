# Dellivery NDR Rescue — Reconciled Context Summary

> Source of truth combining [project_context_specification.md](../project_context_specification.md), NotebookLM **`NDR TMS PIPELINE`** (`122d0d63-5051-4c1b-a55f-ce4baeee7edb`: `Build.md`, `Digital Horizons`, `NDR Rescue Architecture`), and owner decisions (Q1–Q11).

## 1. Golden Rule & Architecture
- **Golden Rule:** AI understands and recommends. **Java validates and executes.** Dellivery TMS performs the actual shipment write. Neither AI model may execute unchecked TMS writes or bypass `STOP`/opt-out.
- **Monorepo Layout:**
  - `backend/` — Java 21, Spring Boot 3.4.3 modular monolith (`mvnw.cmd`, Spring Web, Spring Data JPA/Hibernate, Spring RestClient, Resilience4j, JUnit 5, Mockito, Springdoc OpenAPI). Config via `application.properties` (plus gitignored `application-local.properties` for local dev).
  - `frontend/` — Next.js (JavaScript), Tailwind CSS, Lucide React (tokens in `DESIGN.md`).
  - `docs/` — Context summary, architecture, design & sprint tickets, discovery doc, test log, AI usage log.
- **Deployment Split:**
  - Frontend → **Vercel** (Ops Console + Admin Demo controls + WhatsApp-style customer simulator).
  - Backend → **Render** (**webhook-only in prod**; poller disabled via `app.tms.polling.enabled=false`).

## 2. Database & Memory (No Flyway)
- **PostgreSQL (Source of Truth):** Local PostgreSQL for `dev`, **Supabase PostgreSQL** for `prod` (`project_ref=dsaitqcfruxreanjjbcx`).
- **Migrations:** **No Flyway.** Single canonical `backend/src/main/resources/schema.sql` applied directly; `spring.jpa.hibernate.ddl-auto=validate` in `prod` (`update` optional in local `dev`).
- **12 Canonical Tables:**
  1. `brand_configs` (seeded with real TMS brands + `DEFAULT`)
  2. `shipments`
  3. `conversations`
  4. `messages` (PII-masked)
  5. `shipment_events`
  6. `rescue_outcomes`
  7. `idempotency_records` (unique `idempotency_key`)
  8. `ai_usage_logs` (exact per-call token & USD cost attribution)
  9. `ndr_queue` (durable webhook/poll intake queue)
  10. `queue_control` (persistent NDR Intake Pause state)
  11. `user_preferences` (operator console preferences)
  12. `ops_users` (Ops Console accounts)
- **Redis Scratchpad (Ephemeral Docker in `dev`, Redis Cloud in `prod`):**
  - Local `dev`: ephemeral Docker `redis/redis-stack` via `docker-compose.yml` (`redis://localhost:6379`, RedisInsight on `http://localhost:8001`, no persistent volume, no PostgreSQL container).
  - Production (`prod`): mandatory Redis Cloud Essentials DB `ndr-rp` (subscription `3530514`, database `14861323`), connection string in `.env`/Render env as `REDIS_URL`.
  - Parity: both environments use `StringRedisTemplate` with `ndr:<entity>:<id>` key prefixes, mandatory TTL on every cache key, and `SCAN` (never `KEYS`). Do not introduce RedisJSON/RediSearch-only backend code paths.
  - Used for: recent redacted turns (15–60 min TTL), per-AWB dedup locks (30–60s TTL), 30 req/min TMS rate-limit buckets, and `429 Retry-After` cooldowns. Always fall back to PostgreSQL on cache miss.
  - **No `pgvector` for customer chats** (state-machine problem + PII leakage risk).

## 3. Dual AI Layer & Real Token Pricing (Zero Mock Prices)
- **System One (`gemini-decision-2`):** Decisions API — intent, sentiment, escalation, workflow, and customer agreement (`choice`, `noul`, `score` question types; calibrated probabilities, 0 output tokens).
  - Token fields: `total_input_tokens` / `initial_input_tokens`, `total_cached_tokens`, `total_output_tokens`, `total_thought_tokens`, `total_tokens` (fallback: `usageMetadata.promptTokenCount`).
  - Default Paid Tier rate (configurable in `application.properties`): `0.10` USD / 1M input tokens.
  - Formula:
    `request_cost_usd = ((shared_input_tokens + sum(question_tokens)) * decision_input_rate_per_1m) / 1_000_000`
- **System Two (`gemini-3.5-flash-lite`):** Multilingual understanding, permitted non-sensitive extraction, clarification, and natural replies (`en`, `hi`, `ta`).
  - **API gotcha:** Do not send custom `temperature`, `top-K`, or `top-P`; ensure request never ends on a model turn.
  - Token fields (`usageMetadata`): `promptTokenCount`, `cachedContentTokenCount`, `candidatesTokenCount`, `thoughtsTokenCount`, `totalTokenCount`.
  - Default Paid Tier rates (configurable in `application.properties`): `0.30` USD / 1M input, `0.03` USD / 1M cached input, `2.50` USD / 1M output+thinking.
  - Formula:
    `message_cost_usd = ((prompt_tokens - cached_tokens) * input_rate_per_1m + cached_tokens * cached_input_rate_per_1m + (output_tokens + thinking_tokens) * output_rate_per_1m) / 1_000_000`
- **Currency & Storage:** Store exact USD cost per call in `ai_usage_logs` (`numeric(12, 8)`). Display INR using configurable `app.pricing.usd-to-inr` in `application.properties`. **No dummy/mock rescue prices.**

## 4. Safety Gates & Policy Rules (Owner-Locked)
1. **Text-Only Customer Messages (Q6 Override):** NotebookLM confirms text-only is fine (uploads were optional). Any non-text customer message/attachment → immediate Java reply `"Please reply in text"` (0 AI tokens, never forwarded to Gemini).
2. **Explicit `STOP` / Opt-Out:** Immediate Java `StopDetectionService` (0 AI calls) → `OPTED_OUT` + `POST /v1/shipments/{awb}/opt-out` + permanent outbound block. On combined message (*"cancel my order and stop messaging me"*), run `isExplicitOptOut` FIRST and log refusal intent on timeline.
3. **Natural-Language Refusal:** Route to Decision 2 (`REFUSE_DELIVERY`) → ask confirmation → `POST /v1/shipments/{awb}/rto`. Do not conflate with `OPTED_OUT`.
4. **Max Attempts (`attempt_no > 5`):** Configurable `app.ndr.max-attempts=5`. `attempt_no == 5` runs normal flow. `attempt_no > 5` auto-executes `POST /v1/shipments/{awb}/rto` with `Idempotency-Key: AUTO-RTO-MAX-ATTEMPTS-{awb}`, `outcome = "RTO_AUTO_MAX_ATTEMPTS"`, 0 AI calls. If already `OPTED_OUT`, execute TMS RTO write but send zero messages.
5. **PII Firewall (`PiiProtectionService`):** Redact/strip phone numbers, raw street addresses, and sensitive fields before calling either Gemini model or writing logs.
6. **Language Resolution:** `preferred_language` (nested under `customer` or top-level in webhook/polling): `en` → English, `hi` → Hindi, `ta` → Tamil, legacy `hinglish` → `hi`, `null`/blank/unknown → `en`. Persist `conversations.language` across turns.
7. **IST & Sunday Validation:** Reschedule date must be IST `today` through `+3 days`, **no Sundays**. Slot must be `morning`, `afternoon`, or `evening`.
8. **Pincode Gate:** Always call `GET /v1/pincodes/{pincode}` **before** `POST /v1/shipments/{awb}/address`. Unserviceable blocks write and replies warmly asking for another serviceable pincode/landmark.
9. **Explicit Confirmation Gate:** Mandatory `WAITING_FOR_CONFIRMATION` before `reattempt`, `address`, `payment-mode`, or `rto`.
10. **No False Promises:** Never promise discounts, refunds, or free delivery. Do not argue when customer says "not ordered". Politely close abusive chats.
11. **No "Talk to Human" Button:** Escalate (`ESCALATED`) only on explicit person/call request, safety/escalation threshold, or 2nd SLA timeout.
12. **No-Response SLA Timer:** Prod defaults = **4h wait → 1 reminder → 12h wait → `ESCALATED`** (configurable in `application.properties`, fast demo profile supported).

## 5. State Machine (`ConversationStatus`)
`CREATED` → `WAITING_FOR_CUSTOMER` → `COLLECTING_DETAILS` → `WAITING_FOR_CONFIRMATION` → `ACTION_PENDING` → `RESOLVED` | `ESCALATED` | `OPTED_OUT`

## 6. TMS Endpoints (`https://d2fx6o52qv8n2b.cloudfront.net`)
- Auth: `Authorization: Bearer ${TMS_API_KEY}`, `Idempotency-Key` on all writes.
- Limits: 30 req/min per key, honor `429 Retry-After`, retry transient `5xx` with backoff.
- Endpoints: `GET /v1/ndr`, `GET /v1/shipments/{awb}`, `GET /v1/pincodes/{pincode}`, `POST /v1/shipments/{awb}/reattempt`, `POST /v1/shipments/{awb}/address`, `POST /v1/shipments/{awb}/payment-mode`, `POST /v1/shipments/{awb}/rto`, `POST /v1/shipments/{awb}/opt-out`, `POST /v1/webhooks`, `POST /v1/sandbox/ndr`.
- **Actual TMS Brands to seed in `brand_configs`:** Wakefit, boAt, Mamaearth, Plum, Sugar Cosmetics, Bewakoof, Lenskart Lite, Bombay Shaving Co, Snitch, The Souled Store, `DEFAULT`.

## 7. Admin Auth (Hackathon Demo)
- Login screen with **prefilled test admin email & password** sourced from env/properties (never hardcoded production secrets) protecting Ops Console & Admin Demo Panel.

## 8. Submission Deliverables
- **Mandatory:** Discovery doc (≤2 pages), Architecture doc, Data model (`schema.sql`), Spring Boot backend, Next.js Ops Console, TMS integration, 8 starter/closing templates + reason-specific AI flows, multilingual (`en`/`hi`/`hinglish`/`ta`), human takeover, timeline & write-back, safety & PII protection, `README.md`, `.env.example`, test logins, test log, AI usage log.
- **Good-to-have:** 300-conversation evaluation harness (240 dev / 60 holdout), real token-based cost-per-rescue, per-brand config, pincode serviceability, native Tamil/Hindi scripts.
