package com.dellivery.ndr.service;

import com.dellivery.ndr.entity.domain.NdrReasonCode;
import com.dellivery.ndr.entity.NdrEventLog;
import com.dellivery.ndr.entity.NdrSyncBatch;
import com.dellivery.ndr.entity.QueueControl;
import com.dellivery.ndr.queue.PgmqClient;
import com.dellivery.ndr.queue.PgmqMessage;
import com.dellivery.ndr.repository.NdrEventLogRepository;
import com.dellivery.ndr.repository.NdrSyncBatchRepository;
import com.dellivery.ndr.repository.QueueControlRepository;
import com.dellivery.ndr.service.NdrIngestionService.NdrWebhookPayload;
import com.dellivery.ndr.sse.QueueChangedEvent;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class NdrQueueService {

    private static final int CONTROL_ROW_ID = 1;

    public static final String EVENT_PROCESSING = "PROCESSING";
    public static final String EVENT_COMPLETED = "COMPLETED";
    public static final String EVENT_FAILED = "FAILED";

    private static final String STATUS_QUEUED = "QUEUED";
    private static final String STATUS_PROCESSING = "PROCESSING";
    private static final String STATUS_COMPLETED = "COMPLETED";
    private static final String STATUS_SENT = "SENT";
    private static final String STATUS_FAILED = "FAILED";

    private final PgmqClient pgmqClient;
    private final QueueControlRepository controlRepo;
    private final NdrEventLogRepository eventLogRepo;
    private final NdrSyncBatchRepository syncBatchRepo;
    private final JdbcTemplate jdbcTemplate;
    private final NdrIngestionService ingestionService;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final ApplicationEventPublisher eventPublisher;
    @Value("${app.queue.name}")
    private final String queueName;
    @Value("${app.queue.worker-threads}")
    private final int workerThreads;
    @Value("${app.queue.max-retries}")
    private final int maxRetries;
    @Value("${app.queue.visibility-timeout-seconds}")
    private final int visibilityTimeoutSeconds;

    /**
     * Consumer-side deduplication key: {awb_number}_{attempt_number} (ADR-0008).
     */
    public String computeEventKey(String awb, int attemptNo) {
        String cleanAwb = awb == null ? "" : awb.trim();
        return cleanAwb + "_" + attemptNo;
    }

    /**
     * Push a raw NDR payload straight into pgmq {@code ndr_events} without producer-side deduplication.
     */
    public EnqueueResult enqueue(NdrWebhookPayload payload, String source, String ndrId) {
        String awb = payload.awb().trim();
        int attemptNo = payload.attemptNo() == null ? 1 : payload.attemptNo();
        String reasonCode = NdrReasonCode.normalize(payload.reasonCode());
        String brandName = NdrIngestionService.normalizeBrandName(payload.brandName());
        String eventKey = computeEventKey(awb, attemptNo);
        Instant now = clock.instant();

        QueuedNdrEnvelope envelope = new QueuedNdrEnvelope(
                eventKey, source, awb, attemptNo, reasonCode, brandName, payload, now, null
        );
        long msgId = pgmqClient.send(queueName(), serializeJson(envelope));
        log.info("[QUEUE] Enqueued raw NDR to pgmq msgId={} awb={} source={} eventKey={} reason={} attempt={}",
                msgId, awb, source, eventKey, reasonCode, attemptNo);
        notifyQueueChanged(QueueChangedEvent.Reason.ENQUEUE);
        return new EnqueueResult(true, "queued", eventKey, awb, source);
    }

    /**
     * Push all raw NDR payloads from a batch straight into pgmq {@code ndr_events}
     * via a single {@code pgmq.send_batch()} call without producer-side deduplication.
     */
    public BatchEnqueueResult enqueueBatch(List<EnqueueCandidate> candidates, String source, int maxToEnqueue) {
        if (candidates == null || candidates.isEmpty() || maxToEnqueue <= 0) {
            return new BatchEnqueueResult(0, 0, 0);
        }

        int limit = Math.min(candidates.size(), maxToEnqueue);
        Instant now = clock.instant();
        List<String> messagesJson = new ArrayList<>(limit);
        for (int i = 0; i < limit; i++) {
            EnqueueCandidate c = candidates.get(i);
            String awb = c.payload().awb().trim();
            int attemptNo = c.payload().attemptNo() == null ? 1 : c.payload().attemptNo();
            String reasonCode = NdrReasonCode.normalize(c.payload().reasonCode());
            String brandName = NdrIngestionService.normalizeBrandName(c.payload().brandName());
            String eventKey = computeEventKey(awb, attemptNo);
            QueuedNdrEnvelope envelope = new QueuedNdrEnvelope(
                    eventKey, source, awb, attemptNo, reasonCode, brandName, c.payload(), now, null
            );
            messagesJson.add(serializeJson(envelope));
        }

        pgmqClient.sendBatch(queueName(), messagesJson);
        int enqueued = messagesJson.size();
        log.info("[QUEUE] Batch enqueued {} raw message(s) to pgmq (source={})", enqueued, source);
        notifyQueueChanged(QueueChangedEvent.Reason.ENQUEUE_BATCH);
        return new BatchEnqueueResult(limit, enqueued, 0);
    }

    public NdrSyncBatch recordSyncBatch(String source, int fetched, int enqueued, int duplicates) {
        String safeSource = normalizeBatchSource(source);
        NdrSyncBatch saved = syncBatchRepo.saveAndFlush(new NdrSyncBatch(
                safeSource,
                Math.max(0, fetched),
                Math.max(0, enqueued),
                Math.max(0, duplicates),
                clock.instant()
        ));
        log.info("[QUEUE] Persisted sync batch id={} source={} fetched={} enqueued={} duplicates={}",
                saved.getId(), saved.getSource(), saved.getFetched(), saved.getEnqueued(), saved.getDuplicates());
        notifyQueueChanged(QueueChangedEvent.Reason.ENQUEUE_BATCH);
        return saved;
    }

    private void incrementDuplicateCount(String source) {
        String safeSource = normalizeBatchSource(source);
        Optional<NdrSyncBatch> latest = syncBatchRepo.findTopBySourceOrderBySyncedAtDescIdDesc(safeSource);
        if (latest.isPresent()) {
            jdbcTemplate.update(
                    "UPDATE ndr_sync_batches SET duplicates = duplicates + 1 WHERE id = ?",
                    latest.get().getId()
            );
            return;
        }
        syncBatchRepo.saveAndFlush(new NdrSyncBatch(safeSource, 0, 0, 1, clock.instant()));
    }

    private static String normalizeBatchSource(String source) {
        if (source == null || source.isBlank()) {
            return "WEBHOOK";
        }
        return switch (source.trim().toUpperCase()) {
            case "POLL" -> "POLL";
            case "MANUAL_SYNC" -> "MANUAL_SYNC";
            default -> "WEBHOOK";
        };
    }

    @Transactional
    public boolean isPaused() {
        return controlRepo.findById(CONTROL_ROW_ID)
                .map(QueueControl::isAutoDispatchPaused)
                .orElse(false);
    }

    @Transactional
    public boolean setPaused(Boolean requestedPaused) {
        QueueControl control = controlRepo.findById(CONTROL_ROW_ID)
                .orElseGet(() -> new QueueControl(CONTROL_ROW_ID, false));
        boolean next = requestedPaused == null ? !control.isAutoDispatchPaused() : requestedPaused;
        control.setAutoDispatchPaused(next);
        control.setUpdatedAt(clock.instant());
        controlRepo.saveAndFlush(control);
        log.info("NDR Intake Pause updated: auto_dispatch_paused={}", next);
        notifyQueueChanged(QueueChangedEvent.Reason.PAUSE_TOGGLE);
        return next;
    }

    public boolean drainOne() {
        if (isPaused()) {
            return false;
        }
        int vtSeconds = Math.max(1, visibilityTimeoutSeconds);
        List<PgmqMessage> messages = pgmqClient.read(queueName(), vtSeconds, 1);
        if (messages.isEmpty()) {
            return false;
        }

        PgmqMessage msg = messages.getFirst();
        int maxRetries = Math.max(1, this.maxRetries);
        QueuedNdrEnvelope envelope = deserializeEnvelope(msg.message());
        String awb = envelope.awb() == null ? "" : envelope.awb().trim();
        int attemptNo = envelope.attemptNo() > 0 ? envelope.attemptNo() : 1;
        String eventKey = computeEventKey(awb, attemptNo);
        Instant now = clock.instant();

        ClaimOutcome claim = claimEvent(eventKey, awb, attemptNo, null, msg.readCt(), maxRetries, now);
        if (claim == ClaimOutcome.SKIP_DUPLICATE) {
            incrementDuplicateCount(envelope.source());
            pgmqClient.delete(queueName(), msg.msgId());
            log.info("[QUEUE] Duplicate event skipped & deleted msgId={} eventKey={} source={}",
                    msg.msgId(), eventKey, envelope.source());
            notifyQueueChanged(QueueChangedEvent.Reason.SKIP_DUPLICATE);
            return true;
        }
        if (claim == ClaimOutcome.SKIP_EXHAUSTED) {
            pgmqClient.delete(queueName(), msg.msgId());
            log.info("[QUEUE] Exhausted event skipped & deleted msgId={} eventKey={}", msg.msgId(), eventKey);
            notifyQueueChanged(QueueChangedEvent.Reason.WORKER_FAILED);
            return true;
        }
        if (claim == ClaimOutcome.IN_FLIGHT) {
            log.info("[QUEUE] Event already PROCESSING, skipping msgId={} eventKey={}", msg.msgId(), eventKey);
            return true;
        }

        notifyQueueChanged(QueueChangedEvent.Reason.WORKER_CLAIM);
        try {
            log.info("[QUEUE] Processing pgmq msgId={} awb={} source={} eventKey={} readCt={}/{}",
                    msg.msgId(), awb, envelope.source(), eventKey, msg.readCt(), maxRetries);
            ingestionService.ingestNdrCreated(envelope.payload());
            updateEventStatus(eventKey, EVENT_COMPLETED);
            pgmqClient.delete(queueName(), msg.msgId());
            log.info("[QUEUE] Completed & deleted pgmq msgId={} eventKey={}", msg.msgId(), eventKey);
            notifyQueueChanged(QueueChangedEvent.Reason.WORKER_COMPLETED);
        } catch (Exception ex) {
            String error = truncate(ex.getMessage(), 1000);
            log.warn("Queue worker failed for pgmq msgId={} eventKey={} (attempt {}/{}): {}",
                    msg.msgId(), eventKey, msg.readCt(), maxRetries, error);
            updateEventStatus(eventKey, EVENT_FAILED);
            boolean exhausted = msg.readCt() >= maxRetries;
            if (exhausted) {
                pgmqClient.delete(queueName(), msg.msgId());
                log.warn("[QUEUE] Exhausted retries, marked FAILED & deleted pgmq msgId={} eventKey={}",
                        msg.msgId(), eventKey);
            }
            notifyQueueChanged(exhausted ? QueueChangedEvent.Reason.WORKER_FAILED : QueueChangedEvent.Reason.WORKER_RETRY);
        }
        return true;
    }

    private ClaimOutcome claimEvent(
            String eventKey,
            String awb,
            int attemptNo,
            String customerId,
            int readCt,
            int maxRetries,
            Instant now
    ) {
        Timestamp ts = Timestamp.from(now);
        int inserted;
        try {
            inserted = jdbcTemplate.update(
                    """
                    INSERT INTO ndr_event_log (event_key, awb_number, attempt_number, customer_id, status, created_at, updated_at)
                    SELECT ?, ?, ?, ?, ?, ?, ?
                    WHERE NOT EXISTS (SELECT 1 FROM ndr_event_log WHERE event_key = ?)
                    """,
                    eventKey, awb, attemptNo, customerId, EVENT_PROCESSING, ts, ts, eventKey
            );
        } catch (DuplicateKeyException race) {
            inserted = 0;
        }

        if (inserted > 0) {
            return ClaimOutcome.CLAIMED;
        }

        String existingStatus = jdbcTemplate.queryForObject(
                "SELECT status FROM ndr_event_log WHERE event_key = ?",
                String.class,
                eventKey
        );

        if (EVENT_COMPLETED.equals(existingStatus)) {
            return ClaimOutcome.SKIP_DUPLICATE;
        }
        if (EVENT_FAILED.equals(existingStatus)) {
            if (readCt >= maxRetries) {
                return ClaimOutcome.SKIP_EXHAUSTED;
            }
            int flipped = jdbcTemplate.update(
                    """
                    UPDATE ndr_event_log
                    SET status = ?, updated_at = ?
                    WHERE event_key = ? AND status = ?
                    """,
                    EVENT_PROCESSING, ts, eventKey, EVENT_FAILED
            );
            return flipped > 0 ? ClaimOutcome.CLAIMED : ClaimOutcome.IN_FLIGHT;
        }
        return ClaimOutcome.IN_FLIGHT;
    }

    private void updateEventStatus(String eventKey, String status) {
        jdbcTemplate.update(
                "UPDATE ndr_event_log SET status = ?, updated_at = ? WHERE event_key = ?",
                status, Timestamp.from(clock.instant()), eventKey
        );
    }

    public QueueSnapshot getSnapshot() {
        boolean paused = isPaused();
        int workerThreads = Math.max(1, this.workerThreads);
        Instant now = clock.instant();

        List<PgmqMessage> activeMsgs = pgmqClient.peekQueue(queueName(), 100);
        List<QueueItemView> activeItems = new ArrayList<>(activeMsgs.size());
        for (PgmqMessage msg : activeMsgs) {
            boolean inFlight = msg.readCt() > 0 && msg.vt().isAfter(now);
            activeItems.add(toItemView(msg, inFlight ? STATUS_PROCESSING : STATUS_QUEUED));
        }

        long queuedCount = pgmqClient.queueDepth(queueName());
        long processingCount = 0L;
        long completedCount = 0L;
        long failedCount = 0L;

        List<Map<String, Object>> grouped = jdbcTemplate.queryForList(
                "SELECT status, COUNT(*) AS cnt FROM ndr_event_log GROUP BY status"
        );
        for (Map<String, Object> row : grouped) {
            String status = row.get("status") == null ? "" : row.get("status").toString();
            long cnt = ((Number) row.get("cnt")).longValue();
            switch (status) {
                case EVENT_PROCESSING -> processingCount = cnt;
                case EVENT_COMPLETED -> completedCount = cnt;
                case EVENT_FAILED -> failedCount = cnt;
                default -> {}
            }
        }

        Map<String, Long> counts = new LinkedHashMap<>();
        counts.put(STATUS_QUEUED, queuedCount);
        counts.put(STATUS_PROCESSING, processingCount);
        counts.put(STATUS_COMPLETED, completedCount);
        counts.put(STATUS_SENT, completedCount);
        counts.put(STATUS_FAILED, failedCount);

        List<NdrEventLog> failedRows = eventLogRepo.findTop20ByStatusOrderByUpdatedAtDesc(EVENT_FAILED);
        List<QueueItemView> failedItems = failedRows.stream()
                .map(row -> new QueueItemView(
                        null,
                        row.getEventKey(),
                        null,
                        row.getAwbNumber(),
                        row.getAttemptNumber(),
                        null,
                        null,
                        STATUS_FAILED,
                        0,
                        null,
                        row.getCreatedAt(),
                        row.getUpdatedAt(),
                        row.getUpdatedAt()
                ))
                .toList();

        SyncBatchView lastBatch = syncBatchRepo.findTopByOrderBySyncedAtDescIdDesc()
                .map(b -> new SyncBatchView(
                        b.getId(),
                        b.getSource(),
                        b.getFetched(),
                        b.getEnqueued(),
                        b.getDuplicates(),
                        b.getSyncedAt()
                ))
                .orElse(null);
        long totalDuplicates = syncBatchRepo.sumDuplicates();

        return new QueueSnapshot(paused, workerThreads, counts, activeItems, failedItems, List.of(), lastBatch, totalDuplicates);
    }

    private QueueItemView toItemView(PgmqMessage msg, String status) {
        QueuedNdrEnvelope env = deserializeEnvelope(msg.message());
        Instant createdAt = env.enqueuedAt() != null ? env.enqueuedAt() : msg.enqueuedAt();
        return new QueueItemView(
                msg.msgId(),
                env.dedupKey(),
                env.source(),
                env.awb(),
                env.attemptNo(),
                env.reasonCode(),
                env.brandName(),
                status,
                msg.readCt(),
                env.lastError(),
                createdAt,
                msg.vt(),
                null
        );
    }

    private QueuedNdrEnvelope deserializeEnvelope(String rawJson) {
        try {
            JsonNode node = objectMapper.readTree(rawJson);
            if (node != null && node.isTextual()) {
                node = objectMapper.readTree(node.asText());
            }
            return objectMapper.treeToValue(node, QueuedNdrEnvelope.class);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to deserialize pgmq NDR envelope", ex);
        }
    }

    private String serializeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize NDR queue payload", ex);
        }
    }

    private void notifyQueueChanged(QueueChangedEvent.Reason reason) {
        try {
            eventPublisher.publishEvent(new QueueChangedEvent(reason));
        } catch (Exception ex) {
            log.warn("[QUEUE] Non-blocking SSE notification failed for reason={}: {}", reason, ex.getMessage());
        }
    }

    private String queueName() {
        return queueName;
    }

    private static String truncate(String s, int maxLen) {
        if (s == null) return "Unknown error";
        return s.length() <= maxLen ? s : s.substring(0, maxLen);
    }

    private enum ClaimOutcome {
        CLAIMED,
        SKIP_DUPLICATE,
        SKIP_EXHAUSTED,
        IN_FLIGHT
    }

    public record QueuedNdrEnvelope(
            String dedupKey,
            String source,
            String awb,
            int attemptNo,
            String reasonCode,
            String brandName,
            NdrWebhookPayload payload,
            Instant enqueuedAt,
            String lastError
    ) {}

    public record EnqueueCandidate(NdrWebhookPayload payload, String ndrId) {}

    public record BatchEnqueueResult(int fetched, int enqueued, int duplicates) {}

    public record EnqueueResult(
            boolean queued,
            String status,
            String dedupKey,
            String awb,
            String source
    ) {}

    public record QueueItemView(
            Long id,
            String dedupKey,
            String source,
            String awb,
            int attemptNo,
            String reasonCode,
            String brandName,
            String status,
            int retryCount,
            String lastError,
            Instant createdAt,
            Instant updatedAt,
            Instant processedAt
    ) {}

    public record SyncBatchView(
            Long id,
            String source,
            int fetched,
            int enqueued,
            int duplicates,
            Instant syncedAt
    ) {}

    public record QueueSnapshot(
            boolean paused,
            int workerThreads,
            Map<String, Long> counts,
            List<QueueItemView> activeItems,
            List<QueueItemView> failedItems,
            List<Long> recentSentIds,
            SyncBatchView lastBatch,
            long totalDuplicates
    ) {}
}
