# Architecture — Dellivery NDR Rescue

Multilingual, policy-safe Cash-on-Delivery **NDR** rescue modular monolith (**Java 21 + Spring Boot 3.4.3**) with a **Next.js 15** Ops Console, PostgreSQL source of truth (12 canonical tables), mandatory Redis scratchpad, and dual Gemini AI layer.

## Golden Rule (ADR 0001)

- **Dual Gemini AI** (`gemini-decision-2` + `gemini-3.5-flash-lite`) understands and recommends.
- **Deterministic Java** owns every safety gate, policy validator, confirmation gate, idempotency key, and USD token cost calculation.
- **Dellivery TMS** executes the actual Shipment operation on the existing AWB.

---

## System Architecture Diagram

### Minimal Architecture

[Open minimal architecture on Miro](https://miro.com/app/live-embed/uXjVELh-VgM=/?focusWidget=3458764694375838389&embedMode=view_only_without_ui&embedId=328357339151)

<iframe width="768" height="496" src="https://miro.com/app/live-embed/uXjVELh-VgM=/?focusWidget=3458764694375838389&embedMode=view_only_without_ui&embedId=328357339151" frameborder="0" scrolling="no" allow="fullscreen; clipboard-read; clipboard-write" allowfullscreen></iframe>

![alt text](<hackathon Resources/System Architecture Diagram.svg>)

## Inbound Turn Safety & Routing Pipeline

![alt text](<hackathon Resources/Routing Pipeline.svg>)

## Data Model

### PostgreSQL (`backend/src/main/resources/schema.sql` — 12 Canonical Tables)

One idempotent `schema.sql` is applied to both local dev PostgreSQL and Supabase PostgreSQL; Hibernate validates with `ddl-auto=validate`.

![alt text](<hackathon Resources/data model.svg>)

**Query & Index Performance Strategy (No Full-Table `findAll()`):**
- `OpsAnalyticsService` executes native SQL `COUNT`, `COUNT(DISTINCT awb)`, `SUM`, and `GROUP BY` queries via `JdbcTemplate` (zero full-table dumps of `messages`, `shipments`, `rescue_outcomes`, or `ai_usage_logs`).
- `OpsShipmentService.getFilterOptions()` fetches `brands`, `reasons`, `statuses`, and `languages` in **one `UNION` query** instead of 5 sequential round-trips.
- `NdrQueueService.enqueue()` uses portable `INSERT ... SELECT ... WHERE NOT EXISTS` (single round-trip, zero constraint-error logs on duplicates), `enqueueBatch()` deduplicates an entire TMS sync page in 1 `SELECT ... IN` + 1 batch insert, and `getSnapshot()` uses 1 `GROUP BY status` + projected columns (never transfers `payload_json`).
- Composite indexes added in `schema.sql`: `idx_shipments_updated_at (updated_at DESC)`, `idx_conversations_awb_created (awb, created_at DESC)`, `idx_messages_conv_created (conversation_id, created_at DESC)`, `idx_messages_direction_awb (direction, awb)`, `idx_ndr_queue_status_processed (status, processed_at DESC, id DESC)`.

| #   | Table                 | Purpose                                               | Key Constraints / Notes                                                                                                    |
| --- | --------------------- | ----------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------- |
| 1   | `brand_configs`       | Per-brand policy defaults (10 TMS brands + `DEFAULT`) | `brand_code` PK, `max_attempts`, SLA minutes                                                                               |
| 2   | `shipments`           | Physical COD parcel state                             | `awb` UNIQUE, `brand_code` FK, masked/hashed phone, `opted_out`                                                            |
| 3   | `conversations`       | Rescue state machine per attempt                      | `status` (`CREATED`..`RESOLVED`/`ESCALATED`/`OPTED_OUT`), `human_takeover`, `pending_action`                               |
| 4   | `messages`            | Inbound/outbound conversation log                     | `body_masked` (PII redacted), `template_key`, `ai_model`, `ai_intent`                                                      |
| 5   | `shipment_events`     | Immutable audit timeline                              | `event_type`, `event_source`, `metadata_json`                                                                              |
| 6   | `rescue_outcomes`     | Resolution & cost attribution                         | `outcome`, `idempotency_key`, `total_ai_cost_usd` (`numeric(12,8)`)                                                        |
| 7   | `idempotency_records` | Outbound TMS write deduplication                      | `idempotency_key` UNIQUE, `state`, `response_status`                                                                       |
| 8   | `ai_usage_logs`       | Exact per-call token & USD cost ledger                | `prompt_tokens`, `cached_input_tokens`, `question_tokens`, `output_tokens`, `thought_tokens`, `cost_usd` (`numeric(12,8)`) |
| 9   | `ndr_queue`           | Durable webhook/poll intake queue                     | `dedup_key` UNIQUE, `FOR UPDATE SKIP LOCKED`, `retry_count`                                                                |
| 10  | `queue_control`       | Persistent NDR Intake Pause flag                      | Single row (`id = 1`), survives restarts                                                                                   |
| 11  | `user_preferences`    | Operator console settings                             | `user_email` PK, `country`, `currency`, `show_routing_inspector`                                                           |
| 12  | `ops_users`           | Ops Console accounts                                  | `email` PK, `role`, `active` (demo account seeded in `schema.sql`)                                                         |

### Redis Scratchpad (`RedisScratchpadService.java` — 6 Key Patterns)

Uses `StringRedisTemplate` with mandatory TTL on every key and `SCAN` (never `KEYS`). Falls back cleanly to PostgreSQL on cache miss.

| Key Pattern                       | Type   | Purpose                                             | Default TTL                                  |
| --------------------------------- | ------ | --------------------------------------------------- | -------------------------------------------- |
| `ndr:lock:<awb>:<eventId>`        | String | Per-AWB event dedup lock                            | `60s` (`app.redis.dedup-lock-ttl-seconds`)   |
| `ndr:conv:<awb>:<conversationId>` | List   | Up to 12 masked recent conversation turns           | `30m` (`app.redis.conversation-ttl-minutes`) |
| `ndr:rl:tms:<epochMinute>`        | String | 30 req/min TMS rate-limit counter                   | `60s` (`app.redis.rate-limit-ttl-seconds`)   |
| `ndr:cooldown:tms`                | String | `429 Retry-After` epoch-ms cooldown                 | `Retry-After` seconds                        |
| `ndr:analytics:summary`           | String | Cached zero-PII `/v1/ops/analytics` JSON summary    | `30s`                                        |
| `ndr:filters:shipments`           | String | Cached zero-PII `/v1/ops/shipments/filters` JSON    | `60s`                                        |

---

## Exact Endpoints & AI Identifiers

### Backend REST API (`backend/src/main/java/com/dellivery/ndr/api/`)

- Auth: `POST /v1/auth/login`
- Health: `GET /v1/health`, `GET /actuator/health`, `GET /actuator/info`
- Webhook Intake: `POST /v1/webhooks/ndr` (returns `202 Accepted` after durable enqueue)
- Customer Chat Simulator: `GET /v1/chat/threads`, `POST /v1/chat/turn`, `GET /v1/chat/{awb}`
- Ops Console (Bearer auth):
  - `GET /v1/ops/shipments/filters`, `GET /v1/ops/shipments`, `GET /v1/ops/shipments/{awb}`
  - `POST /v1/ops/conversations/{id}/takeover`, `POST /v1/ops/conversations/{id}/reply`, `POST /v1/ops/conversations/{id}/sla-step`
  - `POST /v1/ops/demo/sandbox-ndr`, `GET /v1/ops/analytics`, `POST /v1/ops/webhooks/register`
  - `GET /v1/ops/queue`, `POST /v1/ops/queue/pause`, `POST /v1/ops/queue/sync`
  - `GET /v1/ops/preferences`, `PUT /v1/ops/preferences`

### Dellivery TMS Integration (`TmsClient.java`)

- `GET /v1/ndr`, `GET /v1/shipments/{awb}`, `GET /v1/pincodes/{pincode}`
- `POST /v1/shipments/{awb}/reattempt`, `/address`, `/payment-mode`, `/rto`, `/opt-out`
- `POST /v1/webhooks`, `POST /v1/sandbox/ndr`

### AI Decision Model Questions & Deterministic Java Pending Actions

Both models operate over strict typed schemas; only deterministic Java executes shipment actions.

- **System One (`gemini-decision-2` `/v1beta/decisions`)** question keys: `intent`, `opt_out`, `refusal`, `escalation`, `needs_generative_reply`, `reply_required`, `language`.
- **Intents (`DecisionModels.Intent`)**: `OPT_OUT_REQUEST`, `REFUSE_DELIVERY`, `ABUSIVE_OR_ANGRY`, `REQUEST_HUMAN`, `NOT_ORDERED`, `CONFIRM_YES`, `CONFIRM_NO`, `PREPAID_SWITCH`, `ADDRESS_UPDATE`, `REATTEMPT`, `UNKNOWN`.
- **Java `PendingAction`**: `REATTEMPT`, `ADDRESS_UPDATE`, `PREPAID_SWITCH`, `RTO`, `OPT_OUT_DISAMBIGUATION`, `NOT_ORDERED_CHECK`.

---

## Key Architectural Trade-Offs (ADRs `0001`–`0005`)

| ADR                                                                 | Decision                                                                                   | Trade-Off & Rationale                                                                                                                             |
| ------------------------------------------------------------------- | ------------------------------------------------------------------------------------------ | ------------------------------------------------------------------------------------------------------------------------------------------------- |
| [0001](docs/adr/0001-dual-model-java-executes.md)                   | Dual Gemini AI recommends; Java validates & executes                                       | Slight extra orchestration code vs zero hallucinated writes, strict PII firewall, and predictable state transitions.                              |
| [0002](docs/adr/0002-webhook-only-prod-no-flyway.md)                | Single canonical `schema.sql`; webhook-only prod default (`app.tms.polling.enabled=false`) | Manual schema apply on Supabase keeps the 12-table schema simple and webhook-only prod preserves the 30 req/min TMS quota.                        |
| [0003](docs/adr/0003-real-token-cost-ledger.md)                     | Exact token-based USD ledger (`numeric(12,8)`) + dynamic `USD_TO_INR`                      | More bookkeeping per call vs auditable, zero-mock cost-per-rescue metrics.                                                                        |
| [0004 (Queue)](docs/adr/0004-postgres-ndr-queue-virtual-threads.md) | Durable PostgreSQL `ndr_queue` + Java 21 virtual-thread workers (`FOR UPDATE SKIP LOCKED`) | Batch dedup (`enqueueBatch`) + `INSERT ... SELECT ... WHERE NOT EXISTS` avoids broker overhead while guaranteeing crash durability, zero error-log churn on duplicates, and operator pause persistence (`queue_control`). |
| [0004 (UI)](docs/adr/0004-monochrome-hairline-ui-redesign.md)       | Pure-white monochrome hairline console with single-page tab state                          | Trades deep-link URLs for one unified distraction-free console with zero routing regression risk.                                                 |
| [0005](docs/adr/0005-shared-context-window-and-system-two-gate.md)  | Bounded 12-message redacted shared window + System One `needs_generative_reply` gate       | Modest System One input tokens per turn vs skipping unnecessary System Two calls while keeping short follow-ups grounded.                         |
