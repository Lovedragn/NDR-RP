# Consumer-Side Deduplication and `ndr_event_log`

_Status: Accepted. Supersedes [ADR-0007 (pgmq NDR Queue with Idempotency Deduplication and DLQ)](./0007-pgmq-ndr-queue.md). Keeps canonical manual `schema.sql` with no Flyway (ADR-0002) and persistent `queue_control` for **NDR Intake Pause**._

## Context

Under ADR-0007, the **Non-Delivery Report** (**NDR**) intake flow performed producer-side deduplication using `idempotency_records`, maintained a second `ndr_events_dlq` queue with `pgmq.archive()`, and used a 10-second visibility timeout. That design mixed inbound queue deduplication with outbound HTTP idempotency and added unnecessary DLQ/archive overhead for a single-queue worker model.

## Decision

1. **Direct producer enqueue with no producer-side deduplication**:
   - The producer pushes raw **Non-Delivery Report** JSON batches straight into the single `ndr_events` queue without checking or writing deduplication records first.
2. **Consumer-side atomic deduplication in `public.ndr_event_log`**:
   - The consumer worker derives `event_key = {awb_number}_{attempt_number}` for each **Shipment** delivery attempt and deduplicates atomically against `public.ndr_event_log`.
3. **Single `ndr_events` queue without DLQ or archiving**:
   - Keep only the single `ndr_events` queue. Remove `ndr_events_dlq` and do not call `pgmq.archive()`.
4. **Explicit message deletion on all terminal paths**:
   - The worker calls `pgmq.delete()` on successful completion, duplicate skip, or final retry failure (`read_ct >= maxRetries`).
5. **30-second visibility timeout (`vt`)**:
   - Set visibility timeout (`vt`) to `30` seconds as a safety leash for crashed or stalled workers. Fast completions call `pgmq.delete()` immediately rather than waiting for `vt` expiry.
6. **Strict separation of `idempotency_records` and `ndr_event_log`**:
   - `idempotency_records` remains strictly for outbound `TmsClient` HTTP mutations (including deterministic auto-**RTO** replay).
   - `public.ndr_event_log` owns inbound **Non-Delivery Report** event deduplication exclusively.
7. **Distinct retry vs. delivery-attempt configuration**:
   - `app.queue.max-retries` (default `5`) bounds queue delivery retries driven by `pgmq` `read_ct` on server crashes or visibility timeouts.
   - `app.ndr.max-attempts` (default `5`) counts courier delivery attempts on a **Shipment** and triggers deterministic auto-**RTO** when exceeded.

## Consequences

- Simpler intake path: raw **Non-Delivery Report** batches enqueue directly into `ndr_events` with one atomic dedup point in the consumer.
- Cleaner failure handling and storage: no `ndr_events_dlq` queue and no archived `pgmq` rows to maintain.
- Clearer boundaries: outbound `TmsClient` idempotency cannot collide with or obscure inbound event deduplication, and queue retry limits cannot be confused with courier delivery attempt limits.
- **Accepted trade-off**: same-attempt updates carrying a different reason code for the same **Shipment** are skipped once `event_key` (`{awb_number}_{attempt_number}`) is recorded in `public.ndr_event_log`.
