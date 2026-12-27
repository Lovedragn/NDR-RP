package com.dellivery.ndr.service;

import com.dellivery.ndr.config.AppProperties;
import com.dellivery.ndr.domain.NdrReasonCode;
import com.dellivery.ndr.domain.entity.NdrQueueEntry;
import com.dellivery.ndr.domain.entity.QueueControl;
import com.dellivery.ndr.repository.NdrQueueRepository;
import com.dellivery.ndr.repository.QueueControlRepository;
import com.dellivery.ndr.service.NdrIngestionService.NdrWebhookPayload;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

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
        Instant now = Instant.now();

        NdrQueueEntry entry = new NdrQueueEntry();
        entry.setDedupKey(dedupKey);
        entry.setSource(source);
        entry.setAwb(awb);
        entry.setAttemptNo(attemptNo);
        entry.setReasonCode(reasonCode);
        entry.setBrandCode(brandCode);
        entry.setPayloadJson(payloadJson);
        entry.setStatus(STATUS_QUEUED);
        entry.setRetryCount(0);
        entry.setCreatedAt(now);
        entry.setUpdatedAt(now);

        try {
            queueRepo.saveAndFlush(entry);
            log.info("[QUEUE] Enqueued id={} awb={} source={} dedupKey={} reason={} attempt={}",
                    entry.getId(), awb, source, dedupKey, reasonCode, attemptNo);
            return new EnqueueResult(true, "queued", dedupKey, awb, source);
        } catch (DataIntegrityViolationException dup) {
            if (queueRepo.findByDedupKey(dedupKey).isPresent()) {
                log.info("[QUEUE] Duplicate ignored awb={} source={} dedupKey={}", awb, source, dedupKey);
                return new EnqueueResult(false, "duplicate", dedupKey, awb, source);
            }
            throw dup;
        }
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
            NdrWebhookPayload payload = objectMapper.readValue(entry.getPayloadJson(), NdrWebhookPayload.class);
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

        Map<String, Long> counts = new LinkedHashMap<>();
        counts.put(STATUS_QUEUED, queueRepo.countByStatus(STATUS_QUEUED));
        counts.put(STATUS_PROCESSING, queueRepo.countByStatus(STATUS_PROCESSING));
        counts.put(STATUS_SENT, queueRepo.countByStatus(STATUS_SENT));
        counts.put(STATUS_FAILED, queueRepo.countByStatus(STATUS_FAILED));

        List<QueueItemView> activeItems = queueRepo
                .findTop100ByStatusInOrderByCreatedAtAscIdAsc(List.of(STATUS_QUEUED, STATUS_PROCESSING))
                .stream()
                .map(QueueItemView::from)
                .toList();

        List<QueueItemView> failedItems = queueRepo
                .findTop20ByStatusOrderByUpdatedAtDesc(STATUS_FAILED)
                .stream()
                .map(QueueItemView::from)
                .toList();

        List<Long> recentSentIds = queueRepo
                .findTop100ByStatusOrderByProcessedAtDescIdDesc(STATUS_SENT)
                .stream()
                .map(NdrQueueEntry::getId)
                .toList();

        return new QueueSnapshot(paused, workerThreads, counts, activeItems, failedItems, recentSentIds);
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
