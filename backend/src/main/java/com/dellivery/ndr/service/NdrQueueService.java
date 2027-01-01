package com.dellivery.ndr.service;

import com.dellivery.ndr.config.AppProperties;
import com.dellivery.ndr.domain.NdrReasonCode;
import com.dellivery.ndr.domain.entity.QueueControl;
import com.dellivery.ndr.queue.PgmqClient;
import com.dellivery.ndr.queue.PgmqMessage;
import com.dellivery.ndr.repository.QueueControlRepository;
import com.dellivery.ndr.service.NdrIngestionService.NdrWebhookPayload;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class NdrQueueService {

    private static final int CONTROL_ROW_ID = 1;
    public static final String OPERATION_NDR_ENQUEUE = "NDR_ENQUEUE";

    private static final String IDEMPOTENCY_PENDING = "PENDING";
    private static final String IDEMPOTENCY_COMPLETED = "COMPLETED";
    private static final String IDEMPOTENCY_FAILED = "FAILED";

    private static final String STATUS_QUEUED = "QUEUED";
    private static final String STATUS_PROCESSING = "PROCESSING";
    private static final String STATUS_SENT = "SENT";
    private static final String STATUS_FAILED = "FAILED";

    private final PgmqClient pgmqClient;
    private final QueueControlRepository controlRepo;
    private final JdbcTemplate jdbcTemplate;
    private final NdrIngestionService ingestionService;
    private final ObjectMapper objectMapper;
    private final AppProperties props;
    private final Clock clock;

    /**
     * Dedup key fallback chain: event_id -> ndr_id -> awb:attempt_no:reason_code
     */
    public String computeDedupKey(NdrWebhookPayload payload, String ndrId) {
        if (payload.eventId() != null && !payload.eventId().isBlank()) {
            return payload.eventId().trim();
        }
        if (ndrId != null && !ndrId.isBlank()) {
            return ndrId.trim();
        }
        String awb = payload.awb() == null ? "" : payload.awb().trim();
        int attemptNo = payload.attemptNo() == null ? 1 : payload.attemptNo();
        String reason = NdrReasonCode.normalize(payload.reasonCode());
        return awb + ":" + attemptNo + ":" + reason;
    }

    public EnqueueResult enqueue(NdrWebhookPayload payload, String source, String ndrId) {
        String awb = payload.awb().trim();
        int attemptNo = payload.attemptNo() == null ? 1 : payload.attemptNo();
        String reasonCode = NdrReasonCode.normalize(payload.reasonCode());
        String brandName = NdrIngestionService.normalizeBrandName(payload.brandName());
        String dedupKey = computeDedupKey(payload, ndrId);
        Instant now = clock.instant();
        Timestamp ts = Timestamp.from(now);

        int inserted;
        try {
            inserted = jdbcTemplate.update(
                    """
                    INSERT INTO idempotency_records (idempotency_key, operation_type, awb, state, created_at, updated_at)
                    SELECT ?, ?, ?, ?, ?, ?
                    WHERE NOT EXISTS (SELECT 1 FROM idempotency_records WHERE idempotency_key = ?)
                    """,
                    dedupKey, OPERATION_NDR_ENQUEUE, awb, IDEMPOTENCY_PENDING, ts, ts, dedupKey
            );
        } catch (DuplicateKeyException race) {
            inserted = 0;
        }

        if (inserted == 0) {
            log.info("[QUEUE] Duplicate ignored awb={} source={} dedupKey={}", awb, source, dedupKey);
            return new EnqueueResult(false, "duplicate", dedupKey, awb, source);
        }

        QueuedNdrEnvelope envelope = new QueuedNdrEnvelope(
                dedupKey, source, awb, attemptNo, reasonCode, brandName, payload, now, null
        );
        try {
            long msgId = pgmqClient.send(queueName(), serializeJson(envelope));
            log.info("[QUEUE] Enqueued to pgmq msgId={} awb={} source={} dedupKey={} reason={} attempt={}",
                    msgId, awb, source, dedupKey, reasonCode, attemptNo);
            return new EnqueueResult(true, "queued", dedupKey, awb, source);
        } catch (Exception ex) {
            jdbcTemplate.update(
                    "DELETE FROM idempotency_records WHERE idempotency_key = ? AND state = ?",
                    dedupKey, IDEMPOTENCY_PENDING
            );
            throw ex;
        }
    }

    /**
     * Batch deduplicate against idempotency_records + send to pgmq in minimal round-trips.
     */
    public BatchEnqueueResult enqueueBatch(List<EnqueueCandidate> candidates, String source, int maxToEnqueue) {
        if (candidates == null || candidates.isEmpty() || maxToEnqueue <= 0) {
            return new BatchEnqueueResult(0, 0, 0);
        }

        List<PreparedRow> prepared = new ArrayList<>(candidates.size());
        Set<String> seenInBatch = new HashSet<>();
        int intraBatchDuplicates = 0;
        for (EnqueueCandidate c : candidates) {
            String dedupKey = computeDedupKey(c.payload(), c.ndrId());
            if (!seenInBatch.add(dedupKey)) {
                intraBatchDuplicates++;
                continue;
            }
            String awb = c.payload().awb().trim();
            int attemptNo = c.payload().attemptNo() == null ? 1 : c.payload().attemptNo();
            String reasonCode = NdrReasonCode.normalize(c.payload().reasonCode());
            String brandName = NdrIngestionService.normalizeBrandName(c.payload().brandName());
            prepared.add(new PreparedRow(dedupKey, awb, attemptNo, reasonCode, brandName, c.payload()));
        }

        Set<String> existingKeys = new HashSet<>();
        if (!prepared.isEmpty()) {
            String placeholders = prepared.stream().map(r -> "?").collect(Collectors.joining(","));
            Object[] params = prepared.stream().map(PreparedRow::dedupKey).toArray();
            List<String> found = jdbcTemplate.queryForList(
                    "SELECT idempotency_key FROM idempotency_records WHERE idempotency_key IN (" + placeholders + ")",
                    String.class,
                    params
            );
            existingKeys.addAll(found);
        }

        int duplicates = intraBatchDuplicates;
        List<PreparedRow> toInsert = new ArrayList<>();
        for (PreparedRow row : prepared) {
            if (existingKeys.contains(row.dedupKey())) {
                duplicates++;
            } else if (toInsert.size() < maxToEnqueue) {
                toInsert.add(row);
            }
        }

        int fetched = prepared.size() + intraBatchDuplicates - Math.max(0, prepared.size() - existingKeys.size() - toInsert.size());
        int enqueued = 0;
        if (!toInsert.isEmpty()) {
            Instant now = clock.instant();
            Timestamp ts = Timestamp.from(now);
            List<Object[]> batchArgs = new ArrayList<>(toInsert.size());
            for (PreparedRow row : toInsert) {
                batchArgs.add(new Object[]{
                        row.dedupKey(),
                        OPERATION_NDR_ENQUEUE,
                        row.awb(),
                        IDEMPOTENCY_PENDING,
                        ts,
                        ts,
                        row.dedupKey()
                });
            }
            int[] results = jdbcTemplate.batchUpdate(
                    """
                    INSERT INTO idempotency_records (idempotency_key, operation_type, awb, state, created_at, updated_at)
                    SELECT ?, ?, ?, ?, ?, ?
                    WHERE NOT EXISTS (SELECT 1 FROM idempotency_records WHERE idempotency_key = ?)
                    """,
                    batchArgs
            );

            List<String> messagesJson = new ArrayList<>(toInsert.size());
            List<String> insertedKeys = new ArrayList<>(toInsert.size());
            for (int i = 0; i < results.length; i++) {
                if (results[i] > 0) {
                    PreparedRow row = toInsert.get(i);
                    QueuedNdrEnvelope envelope = new QueuedNdrEnvelope(
                            row.dedupKey(), source, row.awb(), row.attemptNo(),
                            row.reasonCode(), row.brandName(), row.payload(), now, null
                    );
                    messagesJson.add(serializeJson(envelope));
                    insertedKeys.add(row.dedupKey());
                } else {
                    duplicates++;
                }
            }

            if (!messagesJson.isEmpty()) {
                try {
                    pgmqClient.sendBatch(queueName(), messagesJson);
                    enqueued = messagesJson.size();
                } catch (Exception ex) {
                    for (String key : insertedKeys) {
                        jdbcTemplate.update(
                                "DELETE FROM idempotency_records WHERE idempotency_key = ? AND state = ?",
                                key, IDEMPOTENCY_PENDING
                        );
                    }
                    throw ex;
                }
            }
            log.info("[QUEUE] Batch enqueued {} new message(s) to pgmq, {} duplicate(s) skipped (source={})",
                    enqueued, duplicates, source);
        } else {
            log.info("[QUEUE] Batch skipped all {} duplicate(s) in 1 query (source={})", duplicates, source);
        }
        return new BatchEnqueueResult(fetched, enqueued, duplicates);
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
        return next;
    }

    public boolean drainOne() {
        if (isPaused()) {
            return false;
        }
        int vtSeconds = Math.max(1, props.getQueue().getVisibilityTimeoutSeconds());
        List<PgmqMessage> messages = pgmqClient.read(queueName(), vtSeconds, 1);
        if (messages.isEmpty()) {
            return false;
        }

        PgmqMessage msg = messages.getFirst();
        int maxRetries = Math.max(1, props.getQueue().getMaxRetries());
        QueuedNdrEnvelope envelope = deserializeEnvelope(msg.message());

        try {
            log.info("[QUEUE] Processing pgmq msgId={} awb={} source={} readCt={}/{}",
                    msg.msgId(), envelope.awb(), envelope.source(), msg.readCt(), maxRetries);
            ingestionService.ingestNdrCreated(envelope.payload());
            pgmqClient.archive(queueName(), msg.msgId());
            updateIdempotencyState(envelope.dedupKey(), IDEMPOTENCY_COMPLETED, 200, "archived");
            log.info("[QUEUE] Archived pgmq msgId={} awb={}", msg.msgId(), envelope.awb());
        } catch (Exception ex) {
            String error = truncate(ex.getMessage(), 1000);
            log.warn("Queue worker failed for pgmq msgId={} awb={} (attempt {}/{}): {}",
                    msg.msgId(), envelope.awb(), msg.readCt(), maxRetries, error);
            if (msg.readCt() >= maxRetries) {
                QueuedNdrEnvelope dlqEnvelope = new QueuedNdrEnvelope(
                        envelope.dedupKey(),
                        envelope.source(),
                        envelope.awb(),
                        envelope.attemptNo(),
                        envelope.reasonCode(),
                        envelope.brandName(),
                        envelope.payload(),
                        envelope.enqueuedAt(),
                        error
                );
                pgmqClient.moveToDlq(queueName(), dlqName(), msg.msgId(), serializeJson(dlqEnvelope));
                updateIdempotencyState(envelope.dedupKey(), IDEMPOTENCY_FAILED, 500, error);
                log.warn("[QUEUE] Moved pgmq msgId={} awb={} to DLQ {}", msg.msgId(), envelope.awb(), dlqName());
            } else {
                updateIdempotencyState(envelope.dedupKey(), IDEMPOTENCY_PENDING, null, error);
            }
        }
        return true;
    }

    private void updateIdempotencyState(String dedupKey, String state, Integer status, String body) {
        if (dedupKey == null || dedupKey.isBlank()) {
            return;
        }
        jdbcTemplate.update(
                """
                UPDATE idempotency_records
                SET state = ?, response_status = ?, response_body = ?, updated_at = ?
                WHERE idempotency_key = ?
                """,
                state, status, body, Timestamp.from(clock.instant()), dedupKey
        );
    }

    public QueueSnapshot getSnapshot() {
        boolean paused = isPaused();
        int workerThreads = Math.max(1, props.getQueue().getWorkerThreads());
        Instant now = clock.instant();

        List<PgmqMessage> activeMsgs = pgmqClient.peekQueue(queueName(), 100);
        List<QueueItemView> activeItems = new ArrayList<>(activeMsgs.size());
        long processingCount = 0;
        for (PgmqMessage msg : activeMsgs) {
            boolean inFlight = msg.readCt() > 0 && msg.vt().isAfter(now);
            if (inFlight) {
                processingCount++;
            }
            activeItems.add(toItemView(msg, inFlight ? STATUS_PROCESSING : STATUS_QUEUED));
        }

        long totalActive = pgmqClient.queueDepth(queueName());
        long sentCount = pgmqClient.archiveDepth(queueName());
        long failedCount = pgmqClient.queueDepth(dlqName());
        long queuedCount = Math.max(0L, totalActive - processingCount);

        Map<String, Long> counts = new LinkedHashMap<>();
        counts.put(STATUS_QUEUED, queuedCount);
        counts.put(STATUS_PROCESSING, processingCount);
        counts.put(STATUS_SENT, sentCount);
        counts.put(STATUS_FAILED, failedCount);

        List<QueueItemView> failedItems = pgmqClient.peekQueue(dlqName(), 20).stream()
                .map(msg -> toItemView(msg, STATUS_FAILED))
                .toList();

        List<Long> recentSentIds = pgmqClient.listArchive(queueName(), 100).stream()
                .map(PgmqMessage::msgId)
                .toList();

        return new QueueSnapshot(paused, workerThreads, counts, activeItems, failedItems, recentSentIds);
    }

    private QueueItemView toItemView(PgmqMessage msg, String status) {
        QueuedNdrEnvelope env = deserializeEnvelope(msg.message());
        Instant createdAt = env.enqueuedAt() != null ? env.enqueuedAt() : msg.enqueuedAt();
        Instant processedAt = STATUS_FAILED.equals(status) ? msg.enqueuedAt() : null;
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
                processedAt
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

    private String queueName() {
        return props.getQueue().getName();
    }

    private String dlqName() {
        return props.getQueue().getDlqName();
    }

    private static String truncate(String s, int maxLen) {
        if (s == null) return "Unknown error";
        return s.length() <= maxLen ? s : s.substring(0, maxLen);
    }

    private record PreparedRow(
            String dedupKey,
            String awb,
            int attemptNo,
            String reasonCode,
            String brandName,
            NdrWebhookPayload payload
    ) {}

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

    public record QueueSnapshot(
            boolean paused,
            int workerThreads,
            Map<String, Long> counts,
            List<QueueItemView> activeItems,
            List<QueueItemView> failedItems,
            List<Long> recentSentIds
    ) {}
}
