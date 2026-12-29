# Learn This Project — Short Q&A Walkthrough Guide

A concise, plain-English study guide for **Dellivery NDR Rescue** (`NDR-RP`). Every answer matches the real codebase, ADRs, and configs in this repo.

---

## 1. The Big Picture

**Q: What problem does this project solve?**  
A: When a Cash-on-Delivery (COD) parcel fails delivery, the courier logs an **NDR (Non-Delivery Report)**. If nobody follows up fast, the parcel goes back to the seller (**RTO — Return to Origin**), which wastes shipping money. This app rescues those shipments automatically over multilingual chat (`en`, `hi`, `ta`, Hinglish) before they turn into RTO.

**Q: What is the tech stack?**  
A:
- **Backend:** Java 21 + Spring Boot 3.4.3 modular monolith
- **Frontend:** Next.js 15 (JS, Tailwind CSS, shadcn/ui, Recharts, Lucide React)
- **Database:** PostgreSQL (Supabase in prod, 12 canonical tables)
- **Cache / Scratchpad:** Redis (`redis/redis-stack` locally, Redis Cloud in prod)
- **AI Layer:** Dual Gemini models (`gemini-decision-2` + `gemini-3.5-flash-lite`)
- **External API:** Dellivery TMS (tracks shipments, pincodes, and executes actions)

**Q: Why a modular monolith instead of microservices?**  
A: It is simpler to build, test, deploy, and reason about inside a single Spring Boot app while still keeping clear module boundaries (API controllers, AI layer, TMS client, queue workers, cost ledger, Redis scratchpad).

---

## 2. The Golden Rule (ADR 0001)

**Q: What is the single most important architectural rule in this project?**  
A: **AI understands and recommends. Deterministic Java validates and executes. Dellivery TMS performs the real shipment write.**

**Q: Why not let the LLM call TMS APIs directly?**  
A: LLMs can hallucinate dates, skip confirmation steps, or leak PII. Keeping every safety gate, policy check, confirmation gate, and idempotency key in plain Java guarantees zero hallucinated writes and predictable state transitions.

**Q: Why did you NOT use `pgvector` for customer chats?**  
A: NDR rescue is a strict policy and state-machine problem, not open-ended knowledge search. Vectorizing customer chat transcripts adds unnecessary complexity and PII leakage risk (see `docs/adr/0001-dual-model-java-executes.md`).

---

## 3. Safety Pipeline & Evaluation Order

**Q: What happens when a customer sends an inbound message? (In exact order)**  
A:
1. Already `OPTED_OUT` → stop immediately (no reply, 0 AI).
2. Non-text attachment (e.g., image/voice) → reply `"Please reply in text"` (0 AI).
3. Explicit `STOP` → opt out immediately (**beats Human Takeover**, 0 AI).
4. `attempt_no > 5` → deterministic auto-RTO with key `AUTO-RTO-MAX-ATTEMPTS-{awb}` (0 AI).
5. `human_takeover == true` → pause bot so human ops agent handles it (0 AI).
6. PII redaction → mask sensitive data (like phone numbers) before calling AI.
7. **System One** (`gemini-decision-2`) classifies intent + safety probabilities.
8. Deterministic Java validators & confirmation gate (e.g., IST/Sunday check, pincode serviceability check before address update, confirm before RTO).
9. **System Two** (`gemini-3.5-flash-lite`) drafts a reply *only* when `needs_generative_reply` is true and templates cannot cover the turn.

**Q: Why does `STOP` beat Human Takeover?**  
A: Legal/compliance safety. If a customer says `STOP`, outbound messaging must stop permanently even if a human operator currently owns the thread.

**Q: What is the difference between Opt-Out and Refusal?**  
A:
- **Opt-Out** (`STOP`): Permanently blocks all outbound messages for that shipment.
- **Refusal** (e.g., *"cancel my order"*): Customer declines the parcel. Requires explicit confirmation before triggering irreversible **RTO**.

**Q: What happens with natural-language stop phrases (not exact `STOP`)?**  
A: System One scores opt-out probability. At `0.80` it disambiguates; at `>= 0.85` it opts out (and `app.ai.opt-out-uncertain-threshold=0.45` controls the uncertain range).

**Q: Why is there NO "Talk to human" button in the customer chat?**  
A: It is a deliberate product/policy invariant. Customers can still ask for a person in text (which escalates cleanly via `REQUEST_HUMAN` intent or SLA timeout), without encouraging instant human bypass on every NDR.

**Q: What is the SLA escalation flow?**  
A: If the customer doesn't reply to the initial **Starter Message**, the scheduler sends one **SLA Reminder** after `240` min (`4h`), then moves the conversation to **Escalated** after `720` min (`12h`). Both delays are configurable and use 0 AI calls.

---

## 4. Dual Gemini AI Layer & Cost Ledger (ADR 0003 & ADR 0005)

**Q: Why use two Gemini models instead of one?**  
A:
- **System One (`gemini-decision-2` via `/v1beta/decisions`)**: Cheap, fast classifier with **0 output tokens**. Answers 7 typed questions: `intent`, `opt_out`, `refusal`, `escalation`, `needs_generative_reply`, `reply_required`, `language`.
- **System Two (`gemini-3.5-flash-lite`)**: Generates short, multilingual replies only when templates aren't enough.

**Q: What context do the AI models see?**  
A: Both receive the **exact same bounded, PII-redacted window** from the *current* conversation only: last 12 redacted messages + current status, pending action, and NDR reason code. We never send cross-shipment history from other AWBs.

**Q: How do you avoid wasting money on System Two?**  
A: Hard deterministic Java paths (opt-out, refusal, escalated, RTO, prepaid switch, address update, complete reattempt) skip System Two completely. For fallthrough turns, System One outputs `needs_generative_reply` to gate whether System Two is even called.

**Q: How do you track AI costs?**  
A: Every live Gemini call stores raw token counts and exact USD cost (`numeric(12,8)`) in PostgreSQL `ai_usage_logs`. No fake/flat mock prices.
- **System One:** `(shared_input_tokens + question_tokens) * $0.10 / 1_000_000` (0 output)
- **System Two:** `((prompt - cached) * $0.30 + cached * $0.03 + (output + thinking) * $2.50) / 1_000_000`
- **Offline fallback:** `fallback_mode = true`, `cost_usd = 0.00000000`.
- **INR display:** Converted dynamically using `USD_TO_INR` (default `85.00` in Render blueprint).

---

## 5. Database (PostgreSQL — ADR 0002)

**Q: How many tables are in PostgreSQL and what are they for?**  
A: **28 canonical tables** defined in `backend/src/main/resources/schema.sql` (17 lookup/reference + 11 operational):
- **Lookup / reference (17):** `brand_configs` (dynamically upserted on NDR ingestion — no forced SQL seed rows), `ndr_reasons` (6 seeded codes), `languages` (`en`, `hi`, `ta`), `cities` (natural `name` PK), `ai_models` (natural `model_name` PK), `payment_modes`, `shipment_statuses`, `conversation_statuses`, `queue_statuses`, `message_templates`, `event_types`, `outcome_types`, `action_types`, `pending_actions`, `operation_types`, `escalation_reasons`, `ai_classifications`.
- **Operational (11):**
  1. `shipments` — COD parcel state (`awb` unique, `brand_name` FK, `city` FK, `payment_mode` FK, `status` FK including `OPTED_OUT`, masked phone)
  2. `conversations` — state machine per attempt (`shipment_id` FK, `human_takeover`, `pending_action` FK, `status` FK)
  3. `messages` — inbound/outbound log (`conversation_id` FK, `body_masked`, `template_id` / `model_name` FKs)
  4. `shipment_events` — immutable audit timeline (`shipment_id` FK, `event_type` FK)
  5. `rescue_outcomes` — resolution snapshot (`shipment_id`, `conversation_id`, `brand_name`, `reason_code`, `language`, `outcome`, `action_taken` FKs)
  6. `idempotency_records` — outbound TMS write deduplication (`operation_type` FK)
  7. `ai_usage_logs` — per-call raw token & exact USD ledger (`model_name` FK)
  8. `ndr_queue` — durable intake queue (`FOR UPDATE SKIP LOCKED`, `status` FK)
  9. `queue_control` — single-row (`id = 1`) persistent **NDR Intake Pause** flag
  10. `user_preferences` — operator console settings
  11. `ops_users` — Ops Console accounts (demo admin seeded idempotently)

**Q: Why is there no Flyway?**  
A: One idempotent `schema.sql` is applied to both local dev Postgres and Supabase Postgres, and Hibernate runs with `spring.jpa.hibernate.ddl-auto=validate` in production. That keeps the 28-table schema simple and transparent with zero migration drift.

**Q: Why use Supabase Session Pooler port `5432` instead of `6543`?**  
A: Port `5432` is IPv4-compatible session pooling that works cleanly with Spring Boot + Hikari (`maximum-pool-size=5` tuned for the 512 MB Render container), avoiding transaction-pooler issues and IPv6-only direct host failures.

---

## 6. Durable Queue & Redis Scratchpad (ADR 0004)

**Q: Why use a PostgreSQL queue (`ndr_queue`) instead of Kafka or RabbitMQ?**  
A: Less operational overhead for a hackathon/small deployment while still guaranteeing crash durability, zero double-sends, and easy operator visibility in the UI.

**Q: How do workers safely claim jobs without double-processing?**  
A: Java 21 virtual-thread workers (`app.queue.worker-threads=2`) claim rows with PostgreSQL `FOR UPDATE SKIP LOCKED`. Deduplication uses fallback chain `event_id -> ndr_id -> awb:attempt_no:reason_code`:
- Single webhook enqueue uses `INSERT ... SELECT ... WHERE NOT EXISTS` (1 round-trip, zero `ERROR` logs on duplicates; catches `DuplicateKeyException` only for same-millisecond races).
- Manual/poll sync uses **`enqueueBatch()`**: 1 `SELECT dedup_key ... WHERE dedup_key IN (...)` per TMS page + batch insert only brand-new rows.
- `getSnapshot()` uses 1 `GROUP BY status` and projects only view columns (never loads heavy `payload_json` blobs).
Transient failures retry up to 3 times before marking `FAILED`, and orphaned `PROCESSING` rows reset to `QUEUED` on boot.

**Q: Why is the pause flag (`NDR Intake Pause`) in Postgres (`queue_control`) and not Redis?**  
A: Redis keys have TTLs and can expire or restart empty. Storing pause state in a single-row Postgres table ensures restarts cannot silently unpause automatic dispatch.

**Q: What are the 4 Redis key patterns?**  
A: Every key uses `StringRedisTemplate`, has a mandatory TTL, and never uses `KEYS` (only `SCAN`):
1. `ndr:lock:<awb>:<eventId>` — dedup lock (`60s` TTL)
2. `ndr:conv:<awb>:<conversationId>` — last 12 masked turns (`30m` TTL)
3. `ndr:rl:tms:<epochMinute>` — 30 req/min TMS rate-limit counter (`60s` TTL)
4. `ndr:cooldown:tms` — `429 Retry-After` epoch-ms cooldown

**Q: What happens if a Redis key misses?**  
A: It falls back cleanly to PostgreSQL (PostgreSQL is the source of truth; Redis is the scratchpad).

---

## 7. Dellivery TMS Integration

**Q: Why is webhook intake (`POST /v1/webhooks/ndr`) async?**  
A: It validates the webhook secret, inserts into `ndr_queue`, and immediately returns `202 Accepted`. It never sends the starter message inline, so slow AI or TMS calls cannot block or time out the webhook.

**Q: Why is TMS polling disabled in production (`app.tms.polling.enabled=false`)?**  
A: Production runs webhook-only to avoid burning the 30 req/min TMS API rate limit quota on background polling.

**Q: How do you protect outbound TMS writes against duplicates and outages?**  
A:
- Every write carries an `Idempotency-Key` stored in `idempotency_records`.
- Transient `5xx` errors retry up to 3 times with backoff using the **same** idempotency key.
- `429 Retry-After` triggers a fail-fast Redis cooldown (`ndr:cooldown:tms`).
- Before `/address` updates, Java checks `GET /v1/pincodes/{pincode}` for serviceability.
- Before `/reattempt`, Java checks IST date and Sunday delivery rules.

---

## 8. Frontend & UI Design (ADR 0004 UI)

**Q: What are the main views in the Ops Console?**  
A: Single-page tab state inside `OpsShell`: Dashboard, Live Agent, Shipments, Analytics (Recharts), Chat Simulator, and Settings/Demo Panel.

**Q: Why a pure-white monochrome hairline UI instead of a WhatsApp-themed simulator?**  
A: For one coherent, distraction-free architectural console where ops triage and simulation share the exact same design system (`DESIGN.md`: `#ffffff` canvas, `border-zinc-200` hairlines, zero drop shadows, `Inter` + `tabular-nums`).

**Q: What trade-off came with single-page tab state?**  
A: You lose deep-link URLs like `/ops/conversations/[id]`, in exchange for zero routing/auth regression risk during the redesign.

---

## 9. Deployment & Security

**Q: Where is everything deployed?**  
A:
- **Frontend:** Vercel (`frontend/` root directory, `NEXT_PUBLIC_API_BASE_URL` pointing to Render)
- **Backend:** Render Docker (`render.yaml`, `plan: free`, `healthCheckPath: /actuator/health`)
- **Database:** Supabase PostgreSQL (Session Pooler port `5432`)
- **Redis:** Redis Cloud (`REDIS_URL`, `APP_REDIS_ENABLED=true`)

**Q: How is the webhook endpoint protected?**  
A: By `TMS_WEBHOOK_SECRET` on Render so unauthorized callers receive `401 Unauthorized`. Admin Ops endpoints require Bearer auth signed with `ADMIN_TOKEN_SECRET`.

**Q: What happens on Render free plan after idle time?**  
A: The backend container sleeps after ~15 min idle, so the first request has a ~30–50s cold start.

---

## 10. Tests, Results & Honest Scope

**Q: What automated tests exist and what do they cover?**  
A: `backend\mvnw.cmd test` runs **172 JUnit 5 tests (0 failures, 0 errors)** across:
- `OpsAnalyticsServiceTest`: runs real H2 `MODE=PostgreSQL` SQL to verify native `COUNT`/`SUM`/`GROUP BY` analytics and exact USD/INR cost math.
- `NdrQueueIntegrationTest`: webhook `202` dedup, batch sync dedup, pause/snapshot, concurrent worker safety, retries → `FAILED`.
- `InboundTurnOrchestratorTest`: dedup, non-text gate, `STOP` beats Human Takeover, refusal confirmation, natural-language stop thresholds, abusive escalation, auto-RTO > 5 attempts, unserviceable pincode, IST/Sunday rules, PII redaction, SLA flow.
- `TmsClientTest`, `AiCostLedgerServiceTest`, `HealthControllerTest`, `TemplateCatalogServiceTest`, `OpsShipmentServiceTest`, `OpsControllerTest`, `GeminiDecisionServiceTest`.
- Frontend builds cleanly with Next.js (check `docs/test-log.md` for latest build output).

**Q: What real production performance bug did you find and fix using Render logs?**  
A: Two big ones:
1. **Manual Sync took ~76s on duplicates:** `enqueue()` previously did `saveAndFlush()` → threw unique-constraint `ERROR` (`353ms`) → ran `findByDedupKey()` (`353ms`) = `706ms` per duplicate. Fixed with `enqueueBatch()` (`SELECT ... IN` + batch `INSERT ... WHERE NOT EXISTS`).
2. **`GET /v1/ops/analytics` took ~2.5s every call:** It previously ran 5 full-table `findAll()` dumps (including all `messages` rows just to count distinct outbound AWBs). Fixed with native SQL aggregates (`COUNT`, `COUNT(DISTINCT awb)`, `SUM`, `GROUP BY`), single `UNION` filter query, and 5 composite indexes in `schema.sql`.

**Q: What were the 300-conversation eval numbers, and is the script still in the repo?**  
A: Results are recorded in `docs/test-log.md` (`offline_deterministic` mode, `$0.00` cost): `dev_accuracy` `0.9375`, `holdout_accuracy` `0.9333`, `stop_compliance` `1.0`, `escalation_recall` `1.0`, `wrong_write_rate` `0.0`. The script itself (`eval/run_eval.py`) was removed during config cleanup — be upfront about that in your walkthrough!

**Q: What is explicitly out of scope?**  
A: Voice calling fallback is out of scope (stretch goal only). Deep-link URLs for individual conversations are not yet implemented.

---

## 11. Rapid-Fire Walkthrough Cheat Sheet

- **"Biggest strength?"** → Deterministic safety + exact token cost ledger. AI never writes directly to TMS.
- **"Biggest trade-off?"** → Postgres `ndr_queue` instead of Kafka (minor polling overhead, much simpler ops) and single-page tab state instead of deep-link routes.
- **"How do you prevent double-sending messages or double-updating shipments?"** → Two layers: `ndr_queue` `dedup_key` for intake, and `idempotency_records` `Idempotency-Key` for outbound TMS writes (plus Redis lock `ndr:lock:<awb>:<eventId>`).
- **"What if Gemini is down or has no API key?"** → Deterministic fast-paths still work with 0 AI calls, and offline fallback records `fallback_mode=true` with `$0.00000000` cost.
- **"How do you keep PII safe?"** → Phone numbers/addresses are redacted before AI calls and in UI detail views, we only pass a 12-message current-conversation window, and we intentionally avoid `pgvector` on chat transcripts.
