# pgmq NDR Queue with Idempotency Deduplication and DLQ

_Status: Superseded by [ADR-0008 (Consumer-Side Deduplication and `ndr_event_log`)](./0008-consumer-side-dedup-and-ndr-event-log.md)._

_Supersedes [ADR-0004 (PostgreSQL NDR Queue with Configurable Virtual-Thread Workers)](./0004-postgres-ndr-queue-virtual-threads.md). Keeps canonical manual `schema.sql` with no Flyway (ADR-0002) and persistent `queue_control` for **NDR Intake Pause**._

## Context

The custom `ndr_queue` PostgreSQL table required manual `FOR UPDATE SKIP LOCKED` claiming, retry/backoff state columns, orphaned `PROCESSING` recovery on boot, and extra indexes/triggers. PostgreSQL already has `pgmq`, a lightweight message queue extension built on standard Postgres tables with native visibility timeouts, `read_ct` tracking, archiving, and zero extra broker infrastructure.

## Decision

1. **Drop `ndr_queue`** and replace it with two `pgmq` queues:
   - `ndr_events` (primary intake queue, configurable via `app.queue.name` / `QUEUE_NAME`)
   - `ndr_events_dlq` (dead-letter queue, configurable via `app.queue.dlq-name` / `QUEUE_DLQ_NAME`)
2. **Reuse `idempotency_records` for deduplication** using the `NDR_ENQUEUE` operation type and the existing dedup fallback chain (`event_id -> ndr_id -> awb:attempt_no:reason_code`).
3. **Configure delivery and retry defaults** via properties and environment variables:
   - `app.queue.max-retries=${QUEUE_MAX_RETRIES:5}`
   - `app.queue.visibility-timeout-seconds=${QUEUE_VISIBILITY_TIMEOUT_SECONDS:10}`
4. **Keep `queue_control`** (single row `id = 1`) for **NDR Intake Pause** so restarts or Redis TTL expiry cannot silently unpause automatic polling or worker dispatch.
5. **Use a `PgmqClient` abstraction** backed by real `pgmq.*` SQL in local/prod PostgreSQL and an in-memory fake for fast, self-contained H2 tests.

## Consequences

- Simpler durable queue semantics: visibility timeout expiry automatically handles crashed worker redelivery without boot-time orphan resets.
- Clean dead-letter isolation via `ndr_events_dlq` after `max-retries` (5) attempts.
- Local PostgreSQL developers must install `pgmq` (`pgmq-extension/sql/pgmq.sql`), and production Supabase must have the `pgmq` extension enabled before applying `schema.sql` or starting the backend.
- Third-party `backend/pgmq/` clone is gitignored and never committed.
