# PostgreSQL NDR Queue with Configurable Virtual-Thread Workers

_Superseded by [ADR-0007 (pgmq NDR Queue with Idempotency Deduplication and DLQ)](./0007-pgmq-ndr-queue.md)._

_Updates ADR-0002 (supersedes the strict webhook-only runtime restriction; keeps canonical manual `schema.sql` with no Flyway)._

All NDR ingestion paths — webhook (`POST /v1/webhooks/ndr`), automatic TMS polling (`GET /v1/ndr`), and manual Sync (`POST /v1/ops/queue/sync`) — enqueue rows into a durable PostgreSQL `ndr_queue` table (`ON CONFLICT (dedup_key) DO NOTHING`) using the dedup fallback chain `event_id -> ndr_id -> awb:attempt_no:reason_code`. Webhooks return `202 Accepted` immediately instead of sending the **Starter Message** inline.

A configurable pool of Java 21 virtual-thread workers (`app.queue.worker-threads`, default `2`) claims rows with `FOR UPDATE SKIP LOCKED`, retries transient failures up to 3 times before marking `FAILED`, and resets orphaned `PROCESSING` rows back to `QUEUED` on boot. This avoids adding a separate broker (Kafka/RabbitMQ) while guaranteeing crash durability, zero double-sends, and clear operator visibility in the Live Agent tab.

Operator pause state (**NDR Intake Pause**) persists in a single-row PostgreSQL `queue_control` table instead of TTL-scoped Redis keys so restarts or key expiry cannot silently unpause automatic polling and worker dispatch.
