package com.dellivery.ndr.service;

import com.dellivery.ndr.config.AppProperties;
import com.dellivery.ndr.domain.NdrReasonCode;
import com.dellivery.ndr.domain.entity.NdrQueueEntry;
import com.dellivery.ndr.domain.entity.QueueControl;
import com.dellivery.ndr.repository.NdrQueueRepository;
import com.dellivery.ndr.repository.QueueControlRepository;
import com.dellivery.ndr.service.NdrIngestionService.NdrWebhookPayload;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.time.Instant;
import java.util.stream.Collectors;

@Service
public class NdrQueueService {

    private static final Logger log = LoggerFactory.getLogger(NdrQueueService.class);
    private static final int CONTROL_ROW_ID = 1;

    private static final String STATUS_QUEUED = "QUEUED";
    private static final String STATUS_PROCESSING = "PROCESSING";
    private static final String STATUS_SENT = "SENT";
    private static final String STATUS_FAILED = "FAILED";

    private final NdrQueueRepository queueRepo;
    private final QueueControlRepository controlRepo;
    private final JdbcTemplate jdbcTemplate;
    private final NdrIngestionService ingestionService;
    private final ObjectMapper objectMapper;
    private final AppProperties props;

    public NdrQueueService(
            NdrQueueRepository queueRepo,
            QueueControlRepository controlRepo,
            JdbcTemplate jdbcTemplate,
            NdrIngestionService ingestionService,
            ObjectMapper objectMapper,
            AppProperties props
    ) {
        this.queueRepo = queueRepo;
        this.controlRepo = controlRepo;
        this.jdbcTemplate = jdbcTemplate;
        this.ingestionService = ingestionService;
        this.objectMapper = objectMapper;
        this.props = props;
    }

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
        String brandCode = (payload.brandCode() == null || payload.brandCode().isBlank())
                ? "DEFAULT"
                : payload.brandCode().trim().toUpperCase(Locale.ROOT);
        String dedupKey = computeDedupKey(payload, ndrId);
        String payloadJson = serializePayload(payload);
        Timestamp now = Timestamp.from(Instant.now());

        // Portable across PostgreSQL & H2: zero ERROR logs on duplicates, single round-trip.
        // Catch DuplicateKeyException only for true same-millisecond concurrent races.
        int inserted;
        try {
            inserted = jdbcTemplate.update(
                    """
                    INSERT INTO ndr_queue (dedup_key, source, awb, attempt_no, reason_code, brand_code, payload_json, status, retry_count, created_at, updated_at)
                    SELECT ?, ?, ?, ?, ?, ?, CAST(? AS jsonb), ?, 0, ?, ?
                    WHERE NOT EXISTS (SELECT 1 FROM ndr_queue WHERE dedup_key = ?)
                    """,
                    dedupKey, source, awb, attemptNo, reasonCode, brandCode, payloadJson, STATUS_QUEUED, now, now, dedupKey
            );
        } catch (org.springframework.dao.DuplicateKeyException race) {
            inserted = 0;
        }
        if (inserted > 0) {
            log.info("[QUEUE] Enqueued awb={} source={} dedupKey={} reason={} attempt={}",
                    awb, source, dedupKey, reasonCode, attemptNo);
            return new EnqueueResult(true, "queued", dedupKey, awb, source);
        }
        log.info("[QUEUE] Duplicate ignored awb={} source={} dedupKey={}", awb, source, dedupKey);
        return new EnqueueResult(false, "duplicate", dedupKey, awb, source);
    }

    /**
     * Batch deduplicate + insert a whole page of NDRs in minimal DB round-trips
     * (1 SELECT IN + 1 batch INSERT ON CONFLICT DO NOTHING).
     */
    public BatchEnqueueResult enqueueBatch(List<EnqueueCandidate> candidates, String source, int maxToEnqueue) {
        if (candidates == null || candidates.isEmpty() || maxToEnqueue <= 0) {
            return new BatchEnqueueResult(0, 0, 0);
        }

        // Pre-compute dedup keys and deduplicate within the batch itself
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
            String brandCode = (c.payload().brandCode() == null || c.payload().brandCode().isBlank())
                    ? "DEFAULT"
                    : c.payload().brandCode().trim().toUpperCase(Locale.ROOT);
            prepared.add(new PreparedRow(dedupKey, awb, attemptNo, reasonCode, brandCode, c.payload()));
        }

        // ONE round-trip to find all existing dedup keys on this page
        Set<String> existingKeys = new HashSet<>();
        if (!prepared.isEmpty()) {
            String placeholders = prepared.stream().map(r -> "?").collect(Collectors.joining(","));
            Object[] params = prepared.stream().map(PreparedRow::dedupKey).toArray();
            List<String> found = jdbcTemplate.queryForList(
                    "SELECT dedup_key FROM ndr_queue WHERE dedup_key IN (" + placeholders + ")",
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
            Timestamp now = Timestamp.from(Instant.now());
            List<Object[]> batchArgs = new ArrayList<>(toInsert.size());
            for (PreparedRow row : toInsert) {
                batchArgs.add(new Object[]{
                        row.dedupKey(),
                        source,
                        row.awb(),
                        row.attemptNo(),
                        row.reasonCode(),
                        row.brandCode(),
                        serializePayload(row.payload()),
                        STATUS_QUEUED,
                        now,
                        now,
                        row.dedupKey()
                });
            }
            int[] results = jdbcTemplate.batchUpdate(
                    """
                    INSERT INTO ndr_queue (dedup_key, source, awb, attempt_no, reason_code, brand_code, payload_json, status, retry_count, created_at, updated_at)
                    SELECT ?, ?, ?, ?, ?, ?, CAST(? AS jsonb), ?, 0, ?, ?
                    WHERE NOT EXISTS (SELECT 1 FROM ndr_queue WHERE dedup_key = ?)
                    """,
                    batchArgs
            );
            for (int r : results) {
                if (r > 0) {
                    enqueued++;
                } else {
                    duplicates++;
                }
            }
            log.info("[QUEUE] Batch enqueued {} new row(s), {} duplicate(s) skipped (source={})",
                    enqueued, duplicates, source);
        } else {
            log.info("[QUEUE] Batch skipped all {} duplicate(s) in 1 query (source={})", duplicates, source);
        }
        return new BatchEnqueueResult(fetched, enqueued, duplicates);
    }

    private record PreparedRow(
            String dedupKey,
            String awb,
            int attemptNo,
            String reasonCode,
            String brandCode,
            NdrWebhookPayload payload
    ) {}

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
        control.setUpdatedAt(Instant.now());
        controlRepo.saveAndFlush(control);
        log.info("NDR Intake Pause updated: auto_dispatch_paused={}", next);
        return next;
    }

    @Transactional
    public int resetStuckProcessingRows() {
        int reset = jdbcTemplate.update(
                """
                UPDATE ndr_queue
                SET status = ?, updated_at = ?
                WHERE status = ?
                """,
                STATUS_QUEUED, Timestamp.from(Instant.now()), STATUS_PROCESSING
        );
        if (reset > 0) {
            log.info("Startup recovery reset {} stuck PROCESSING row(s) back to QUEUED", reset);
        }
        return reset;
    }

    @Transactional
    public Optional<NdrQueueEntry> claimNextQueued() {
        if (isPaused()) {
            return Optional.empty();
        }
        List<Long> ids = jdbcTemplate.queryForList(
                """
                SELECT id FROM ndr_queue
                WHERE status = ?
                ORDER BY created_at ASC, id ASC
                LIMIT 1
                FOR UPDATE SKIP LOCKED
                """,
                Long.class,
                STATUS_QUEUED
        );
        if (ids.isEmpty()) {
            return Optional.empty();
        }
        Long id = ids.get(0);
        Instant now = Instant.now();
        int claimed = jdbcTemplate.update(
                "UPDATE ndr_queue SET status = ?, updated_at = ? WHERE id = ? AND status = ?",
                STATUS_PROCESSING, Timestamp.from(now), id, STATUS_QUEUED
        );
        if (claimed == 0) {
            return Optional.empty();
        }
        return queueRepo.findById(id);
    }

    public boolean drainOne() {
        Optional<NdrQueueEntry> claimedOpt = claimNextQueued();
        if (claimedOpt.isEmpty()) {
            return false;
        }
        NdrQueueEntry entry = claimedOpt.get();
        int maxRetries = Math.max(1, props.getQueue().getMaxRetries());
        try {
            // H2 PostgreSQL-mode jsonb -> String can return a double-encoded JSON text node.
            JsonNode node = objectMapper.readTree(entry.getPayloadJson());
            if (node != null && node.isTextual()) {
                node = objectMapper.readTree(node.asText());
            }
            NdrWebhookPayload payload = objectMapper.treeToValue(node, NdrWebhookPayload.class);
            log.info("[QUEUE] Processing dequeued id={} awb={} source={} retryCount={}",
                    entry.getId(), entry.getAwb(), entry.getSource(), entry.getRetryCount());
            ingestionService.ingestNdrCreated(payload);
            markSent(entry.getId());
            log.info("[QUEUE] Marked SENT id={} awb={}", entry.getId(), entry.getAwb());
        } catch (Exception ex) {
            log.warn("Queue worker failed for id={} awb={} (attempt {}/{}): {}",
                    entry.getId(), entry.getAwb(), entry.getRetryCount() + 1, maxRetries, ex.getMessage());
            markRetryOrFailed(entry.getId(), ex.getMessage(), maxRetries);
        }
        return true;
    }

    @Transactional
    void markSent(Long id) {
        Timestamp now = Timestamp.from(Instant.now());
        jdbcTemplate.update(
                "UPDATE ndr_queue SET status = ?, last_error = NULL, updated_at = ?, processed_at = ? WHERE id = ?",
                STATUS_SENT, now, now, id
        );
    }

    @Transactional
    void markRetryOrFailed(Long id, String error, int maxRetries) {
        NdrQueueEntry entry = queueRepo.findById(id).orElse(null);
        if (entry == null) {
            return;
        }
        int nextRetries = entry.getRetryCount() + 1;
        Instant now = Instant.now();
        entry.setRetryCount(nextRetries);
        entry.setLastError(truncate(error, 1000));
        entry.setUpdatedAt(now);
        if (nextRetries >= maxRetries) {
            entry.setStatus(STATUS_FAILED);
            entry.setProcessedAt(now);
        } else {
            entry.setStatus(STATUS_QUEUED);
        }
        queueRepo.save(entry);
    }

    public QueueSnapshot getSnapshot() {
        boolean paused = isPaused();
        int workerThreads = Math.max(1, props.getQueue().getWorkerThreads());

        // Single GROUP BY instead of 4 separate countByStatus queries
        Map<String, Long> counts = new LinkedHashMap<>();
        counts.put(STATUS_QUEUED, 0L);
        counts.put(STATUS_PROCESSING, 0L);
        counts.put(STATUS_SENT, 0L);
        counts.put(STATUS_FAILED, 0L);
        jdbcTemplate.query(
                "SELECT status, COUNT(*) AS cnt FROM ndr_queue GROUP BY status",
                rs -> {
                    counts.put(rs.getString("status"), rs.getLong("cnt"));
                }
        );

        // Project only view columns (skip heavy payload_json blobs!)
        List<QueueItemView> activeItems = jdbcTemplate.query(
                """
                SELECT id, dedup_key, source, awb, attempt_no, reason_code, brand_code, status, retry_count, last_error, created_at, updated_at, processed_at
                FROM ndr_queue
                WHERE status IN (?, ?)
                ORDER BY created_at ASC, id ASC
                LIMIT 100
                """,
                NdrQueueService::mapQueueItemView,
                STATUS_QUEUED, STATUS_PROCESSING
        );

        List<QueueItemView> failedItems = jdbcTemplate.query(
                """
                SELECT id, dedup_key, source, awb, attempt_no, reason_code, brand_code, status, retry_count, last_error, created_at, updated_at, processed_at
                FROM ndr_queue
                WHERE status = ?
                ORDER BY updated_at DESC
                LIMIT 20
                """,
                NdrQueueService::mapQueueItemView,
                STATUS_FAILED
        );

        List<Long> recentSentIds = jdbcTemplate.queryForList(
                """
                SELECT id FROM ndr_queue
                WHERE status = ?
                ORDER BY processed_at DESC, id DESC
                LIMIT 100
                """,
                Long.class,
                STATUS_SENT
        );

        return new QueueSnapshot(paused, workerThreads, counts, activeItems, failedItems, recentSentIds);
    }

    private static QueueItemView mapQueueItemView(java.sql.ResultSet rs, int rowNum) throws java.sql.SQLException {
        Timestamp created = rs.getTimestamp("created_at");
        Timestamp updated = rs.getTimestamp("updated_at");
        Timestamp processed = rs.getTimestamp("processed_at");
        return new QueueItemView(
                rs.getLong("id"),
                rs.getString("dedup_key"),
                rs.getString("source"),
                rs.getString("awb"),
                rs.getInt("attempt_no"),
                rs.getString("reason_code"),
                rs.getString("brand_code"),
                rs.getString("status"),
                rs.getInt("retry_count"),
                rs.getString("last_error"),
                created == null ? null : created.toInstant(),
                updated == null ? null : updated.toInstant(),
                processed == null ? null : processed.toInstant()
        );
    }

    private String serializePayload(NdrWebhookPayload payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize NDR queue payload", ex);
        }
    }

    private static String truncate(String s, int maxLen) {
        if (s == null) return "Unknown error";
        return s.length() <= maxLen ? s : s.substring(0, maxLen);
    }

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
            String brandCode,
            String status,
            int retryCount,
            String lastError,
            Instant createdAt,
            Instant updatedAt,
            Instant processedAt
    ) {
        public static QueueItemView from(NdrQueueEntry e) {
            return new QueueItemView(
                    e.getId(),
                    e.getDedupKey(),
                    e.getSource(),
                    e.getAwb(),
                    e.getAttemptNo(),
                    e.getReasonCode(),
                    e.getBrandCode(),
                    e.getStatus(),
                    e.getRetryCount(),
                    e.getLastError(),
                    e.getCreatedAt(),
                    e.getUpdatedAt(),
                    e.getProcessedAt()
            );
        }
    }

    public record QueueSnapshot(
            boolean paused,
            int workerThreads,
            Map<String, Long> counts,
            List<QueueItemView> activeItems,
            List<QueueItemView> failedItems,
            List<Long> recentSentIds
    ) {}
}
