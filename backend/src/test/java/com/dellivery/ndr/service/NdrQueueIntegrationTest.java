package com.dellivery.ndr.service;

import com.dellivery.ndr.controller.OpsQueueController;
import com.dellivery.ndr.controller.WebhookController;
import com.dellivery.ndr.auth.AdminAuthService;
import com.dellivery.ndr.entity.NdrEventLog;
import com.dellivery.ndr.entity.OpsUser;
import com.dellivery.ndr.queue.InMemoryPgmqClient;
import com.dellivery.ndr.queue.PgmqMessage;
import com.dellivery.ndr.repository.IdempotencyRecordRepository;
import com.dellivery.ndr.repository.NdrEventLogRepository;
import com.dellivery.ndr.repository.NdrSyncBatchRepository;
import com.dellivery.ndr.repository.OpsUserRepository;
import com.dellivery.ndr.repository.QueueControlRepository;
import com.dellivery.ndr.service.NdrIngestionService.IngestionResult;
import com.dellivery.ndr.service.NdrIngestionService.NdrWebhookPayload;
import com.dellivery.ndr.service.NdrQueueService.BatchEnqueueResult;
import com.dellivery.ndr.service.NdrQueueService.EnqueueCandidate;
import com.dellivery.ndr.service.NdrQueueService.EnqueueResult;
import com.dellivery.ndr.service.NdrQueueService.QueueSnapshot;
import com.dellivery.ndr.service.TmsPollingService.SyncResult;
import com.dellivery.ndr.service.tms.TmsClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.client.HttpClientErrorException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
class NdrQueueIntegrationTest {

    private static final String QUEUE = "ndr_events";

    @TestConfiguration
    static class MutableClockConfig {
        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock(Instant.parse("2027-01-01T00:00:00Z"));
        }
    }

    static class MutableClock extends Clock {
        private final AtomicReference<Instant> current;

        MutableClock(Instant start) {
            this.current = new AtomicReference<>(start);
        }

        void advance(Duration duration) {
            current.updateAndGet(t -> t.plus(duration));
        }

        void resetTo(Instant instant) {
            current.set(instant);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current.get();
        }
    }

    @Autowired
    private WebhookController webhookController;

    @Autowired
    private OpsQueueController opsQueueController;

    @Autowired
    private NdrQueueService queueService;

    @Autowired
    private InMemoryPgmqClient pgmqClient;

    @Autowired
    private NdrEventLogRepository eventLogRepo;

    @Autowired
    private NdrSyncBatchRepository syncBatchRepo;

    @Autowired
    private IdempotencyRecordRepository idempotencyRepo;

    @Autowired
    private QueueControlRepository controlRepo;

    @Autowired
    private AdminAuthService authService;

    @Autowired
    private OpsUserRepository opsUserRepo;

    @Autowired
    private MutableClock testClock;

    @MockitoBean
    private TmsClient tmsClient;

    @MockitoBean
    private NdrIngestionService ingestionService;

    @BeforeEach
    void setUp() {
        testClock.resetTo(Instant.parse("2027-01-01T00:00:00Z"));
        pgmqClient.reset();
        eventLogRepo.deleteAll();
        syncBatchRepo.deleteAll();
        idempotencyRepo.deleteAll();
        controlRepo.deleteAll();
        queueService.setPaused(false);
        reset(tmsClient, ingestionService);
        if (!opsUserRepo.existsById("admin@dellivery.demo")) {
            opsUserRepo.save(new OpsUser(
                    "admin@dellivery.demo",
                    "$2a$10$3NlrfCDhweANYK8d7aZ3i.SY5jAGanUYBZ2VXqMdW8SdDMl5uPcnW",
                    "Demo Ops Admin",
                    "ADMIN",
                    true
            ));
        }
        authService.authenticate("admin@dellivery.demo", "demo-admin-2026").orElseThrow();
        when(ingestionService.ingestNdrCreated(any()))
                .thenReturn(new IngestionResult(false, "AWB-OK", 1L, "WAITING_FOR_CUSTOMER", "Starter sent"));
    }

    @Test
    void producerEnqueuesDuplicateRawPayloadsWithoutTouchingIdempotencyRecords() {
        NdrWebhookPayload payload = new NdrWebhookPayload(
                "evt-100", "AWB-100", "Wakefit", "Aarav", "9876543210",
                "en", "COD", new BigDecimal("1000.00"), 1, "CUSTOMER_NOT_REACHABLE",
                "No answer", "560034", "Bengaluru", "Karnataka"
        );

        ResponseEntity<EnqueueResult> first = webhookController.onNdrCreated(payload);
        ResponseEntity<EnqueueResult> dup = webhookController.onNdrCreated(payload);

        assertEquals(202, first.getStatusCode().value());
        assertEquals(202, dup.getStatusCode().value());
        assertTrue(first.getBody().queued());
        assertTrue(dup.getBody().queued());
        assertEquals("AWB-100_1", first.getBody().dedupKey());
        assertEquals(2L, pgmqClient.queueDepth(QUEUE));
        assertEquals(0L, idempotencyRepo.count());

        // Same-batch duplicates are both pushed raw in one sendBatch call
        BatchEnqueueResult batch = queueService.enqueueBatch(
                List.of(new EnqueueCandidate(payload, "ndr-1"), new EnqueueCandidate(payload, "ndr-1")),
                "MANUAL_SYNC",
                50
        );
        assertEquals(2, batch.fetched());
        assertEquals(2, batch.enqueued());
        assertEquals(0, batch.duplicates());
        assertEquals(4L, pgmqClient.queueDepth(QUEUE));
        assertEquals(0L, idempotencyRepo.count());
    }

    @Test
    void consumerSkipsCompletedDuplicateAndDeletesMessage() {
        NdrWebhookPayload payload = new NdrWebhookPayload(
                "evt-dup-1", "AWB-DUP-1", "Wakefit", "Aarav", "9876543210",
                "en", "COD", new BigDecimal("1000.00"), 2, "ADDRESS_ISSUE",
                "First remark", "560034", "Bengaluru", "Karnataka"
        );
        NdrWebhookPayload dupSameAttempt = new NdrWebhookPayload(
                "evt-dup-2", "AWB-DUP-1", "Wakefit", "Aarav", "9876543210",
                "en", "COD", new BigDecimal("1000.00"), 2, "COD_NOT_READY",
                "Duplicate attempt with different reason", "560034", "Bengaluru", "Karnataka"
        );

        queueService.enqueue(payload, "WEBHOOK", null);
        queueService.enqueue(dupSameAttempt, "WEBHOOK", null);
        assertEquals(2L, pgmqClient.queueDepth(QUEUE));

        assertTrue(queueService.drainOne());
        assertEquals(1L, pgmqClient.queueDepth(QUEUE));
        NdrEventLog logRow = eventLogRepo.findById("AWB-DUP-1_2").orElseThrow();
        assertEquals("COMPLETED", logRow.getStatus());

        // Second message with same event_key is skipped and deleted
        assertTrue(queueService.drainOne());
        assertEquals(0L, pgmqClient.queueDepth(QUEUE));
        verify(ingestionService, times(1)).ingestNdrCreated(any());
        assertEquals(0L, idempotencyRepo.count());
    }

    @Test
    void failedEventRetriesBeforeMaxRetriesAndTransitionsToCompletedOnSuccess() {
        when(ingestionService.ingestNdrCreated(any()))
                .thenThrow(new RuntimeException("Transient boom"))
                .thenReturn(new IngestionResult(false, "AWB-RETRY", 1L, "WAITING_FOR_CUSTOMER", "Recovered"));

        queueService.enqueue(new NdrWebhookPayload(
                "evt-retry-1", "AWB-RETRY", "Wakefit", "Sam", "9876543213",
                "en", "COD", new BigDecimal("700.00"), 1, "CUSTOMER_NOT_REACHABLE",
                "Retry test", "560034", "Bengaluru", "Karnataka"
        ), "WEBHOOK", null);

        // Attempt 1 fails -> stays in queue, marked FAILED in ndr_event_log
        assertTrue(queueService.drainOne());
        assertEquals(1L, pgmqClient.queueDepth(QUEUE));
        assertEquals("FAILED", eventLogRepo.findById("AWB-RETRY_1").orElseThrow().getStatus());

        // Advance past 30s visibility timeout
        testClock.advance(Duration.ofSeconds(31));

        // Attempt 2 succeeds -> flipped FAILED -> PROCESSING -> COMPLETED and deleted
        assertTrue(queueService.drainOne());
        assertEquals(0L, pgmqClient.queueDepth(QUEUE));
        assertEquals("COMPLETED", eventLogRepo.findById("AWB-RETRY_1").orElseThrow().getStatus());
        verify(ingestionService, times(2)).ingestNdrCreated(any());
    }

    @Test
    void retriesUpToMaxRetriesThenMarksFailedAndDeletesWithoutDlq() {
        when(ingestionService.ingestNdrCreated(any()))
                .thenThrow(new RuntimeException("Downstream boom"));

        queueService.enqueue(new NdrWebhookPayload(
                "evt-fail-1", "AWB-FAIL", "Wakefit", "Sam", "9876543213",
                "en", "COD", new BigDecimal("700.00"), 1, "CUSTOMER_NOT_REACHABLE",
                "Retry test", "560034", "Bengaluru", "Karnataka"
        ), "WEBHOOK", null);

        for (int attempt = 1; attempt <= 4; attempt++) {
            assertTrue(queueService.drainOne());
            assertEquals(1L, pgmqClient.queueDepth(QUEUE));
            PgmqMessage inFlight = pgmqClient.peekQueue(QUEUE, 1).getFirst();
            assertEquals(attempt, inFlight.readCt());
            assertEquals("FAILED", eventLogRepo.findById("AWB-FAIL_1").orElseThrow().getStatus());

            // Advance past 30s visibility timeout so pgmq redelivers
            testClock.advance(Duration.ofSeconds(31));
        }

        // 5th attempt marks FAILED and deletes message from queue (no DLQ move, no archive)
        assertTrue(queueService.drainOne());
        assertEquals(0L, pgmqClient.queueDepth(QUEUE));

        NdrEventLog failed = eventLogRepo.findById("AWB-FAIL_1").orElseThrow();
        assertEquals("FAILED", failed.getStatus());

        QueueSnapshot snap = queueService.getSnapshot();
        assertEquals(0L, snap.counts().get("QUEUED"));
        assertEquals(1L, snap.counts().get("FAILED"));
        assertEquals(1, snap.failedItems().size());
        assertEquals("FAILED", snap.failedItems().getFirst().status());
        assertEquals("AWB-FAIL", snap.failedItems().getFirst().awb());
    }

    @Test
    void pauseStopsDrainingAndSnapshotReportsCountersFromEventLogAndQueue() {
        NdrWebhookPayload payload = new NdrWebhookPayload(
                "evt-pause-1", "AWB-PAUSE", "Wakefit", "Dev", "9876543212",
                "en", "COD", new BigDecimal("999.00"), 1, "CUSTOMER_NOT_REACHABLE",
                "Paused test", "560034", "Bengaluru", "Karnataka"
        );
        webhookController.onNdrCreated(payload);

        ResponseEntity<?> pauseResp = opsQueueController.togglePause(Map.of("paused", true));
        assertEquals(200, pauseResp.getStatusCode().value());
        assertTrue(queueService.isPaused());

        // Worker must NOT drain while paused
        assertFalse(queueService.drainOne());
        verify(ingestionService, times(0)).ingestNdrCreated(any());

        ResponseEntity<?> snapResp = opsQueueController.getQueueSnapshot();
        assertEquals(200, snapResp.getStatusCode().value());
        QueueSnapshot snap = (QueueSnapshot) snapResp.getBody();
        assertNotNull(snap);
        assertTrue(snap.paused());
        assertEquals(2, snap.workerThreads());
        assertEquals(1L, snap.counts().get("QUEUED"));
        assertEquals(0L, snap.counts().get("PROCESSING"));
        assertEquals(0L, snap.counts().get("COMPLETED"));
        assertEquals(0L, snap.counts().get("FAILED"));

        // Resume and drain
        opsQueueController.togglePause(Map.of("paused", false));
        assertTrue(queueService.drainOne());
        verify(ingestionService, times(1)).ingestNdrCreated(any());

        QueueSnapshot afterDrain = queueService.getSnapshot();
        assertEquals(0L, afterDrain.counts().get("QUEUED"));
        assertEquals(1L, afterDrain.counts().get("COMPLETED"));
        assertEquals(1L, afterDrain.counts().get("SENT"));
        assertEquals(0L, afterDrain.counts().get("FAILED"));
        assertEquals("COMPLETED", eventLogRepo.findById("AWB-PAUSE_1").orElseThrow().getStatus());
    }

    @Test
    void manualSyncEnqueuesRawFromTmsClient() {
        when(tmsClient.listNdr("open", 1, 50)).thenReturn("""
                {
                  "items": [
                    {
                      "ndr_id": "tms-ndr-1",
                      "awb": "AWB-SYNC-1",
                      "brand_code": "SNITCH",
                      "attempt_no": 1,
                      "reason_code": "CUSTOMER_NOT_REACHABLE"
                    }
                  ],
                  "next_page": 2
                }
                """);
        when(tmsClient.listNdr("open", 2, 50)).thenReturn("""
                {
                  "items": [
                    {
                      "ndr_id": "tms-ndr-2",
                      "awb": "AWB-SYNC-2",
                      "brand_code": "WAKEFIT",
                      "attempt_no": 2,
                      "reason_code": "ADDRESS_ISSUE"
                    }
                  ],
                  "next_page": null
                }
                """);

        ResponseEntity<?> firstSync = opsQueueController.manualSync();
        assertEquals(200, firstSync.getStatusCode().value());
        SyncResult res1 = (SyncResult) firstSync.getBody();
        assertEquals(2, res1.fetched());
        assertEquals(2, res1.enqueued());
        assertEquals(0, res1.duplicates());
        assertEquals(2L, pgmqClient.queueDepth(QUEUE));

        // Second sync pushes raw again (dedup happens at consumer side via ndr_event_log)
        ResponseEntity<?> secondSync = opsQueueController.manualSync();
        assertEquals(200, secondSync.getStatusCode().value());
        SyncResult res2 = (SyncResult) secondSync.getBody();
        assertEquals(2, res2.fetched());
        assertEquals(2, res2.enqueued());
        assertEquals(0, res2.duplicates());
        assertEquals(4L, pgmqClient.queueDepth(QUEUE));
    }

    @Test
    void concurrentWorkersProcessEachRowExactlyOnce() throws Exception {
        queueService.enqueue(new NdrWebhookPayload(
                "evt-conc-1", "AWB-CONC-1", "Wakefit", "A", "9876543214",
                "en", "COD", new BigDecimal("500.00"), 1, "CUSTOMER_NOT_REACHABLE",
                "Conc", "560034", "Bengaluru", "Karnataka"
        ), "WEBHOOK", null);

        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicInteger processedCount = new AtomicInteger(0);
        try (var exec = Executors.newVirtualThreadPerTaskExecutor()) {
            var f1 = exec.submit(() -> {
                startLatch.await();
                if (queueService.drainOne()) processedCount.incrementAndGet();
                return null;
            });
            var f2 = exec.submit(() -> {
                startLatch.await();
                if (queueService.drainOne()) processedCount.incrementAndGet();
                return null;
            });
            startLatch.countDown();
            f1.get();
            f2.get();
        }

        assertEquals(1, processedCount.get());
        verify(ingestionService, times(1)).ingestNdrCreated(any());
        assertEquals(0L, pgmqClient.queueDepth(QUEUE));
        assertEquals("COMPLETED", eventLogRepo.findById("AWB-CONC-1_1").orElseThrow().getStatus());
    }

    @Test
    @SuppressWarnings("unchecked")
    void manualSyncReturns503WithClearMessageOnTms401WithoutLoggingOutAdmin() {
        when(tmsClient.listNdr("open", 1, 50)).thenThrow(
                HttpClientErrorException.create(
                        HttpStatus.UNAUTHORIZED,
                        "Unauthorized",
                        HttpHeaders.EMPTY,
                        "{\"error\":{\"code\":\"UNAUTHORIZED\",\"message\":\"Missing or invalid API key\"}}".getBytes(),
                        null
                )
        );

        ResponseEntity<?> resp = opsQueueController.manualSync();
        assertEquals(503, resp.getStatusCode().value());
        Map<String, Object> body = (Map<String, Object>) resp.getBody();
        assertNotNull(body);
        assertTrue(String.valueOf(body.get("error")).contains("TMS_API_KEY"));
    }

    @Test
    void manualSyncStopsAfterFiftyNewlyEnqueuedNdrs() {
        StringBuilder p1 = new StringBuilder("{\"items\":[");
        for (int i = 1; i <= 50; i++) {
            if (i > 1) p1.append(',');
            p1.append("{\"ndr_id\":\"cap-").append(i)
                    .append("\",\"awb\":\"AWB-CAP-").append(i)
                    .append("\",\"attempt_no\":1,\"reason_code\":\"CUSTOMER_NOT_REACHABLE\"}");
        }
        p1.append("],\"next_page\":2}");

        when(tmsClient.listNdr("open", 1, 50)).thenReturn(p1.toString());
        when(tmsClient.listNdr("open", 2, 50)).thenReturn("""
                {"items":[{"ndr_id":"cap-51","awb":"AWB-CAP-51","attempt_no":1,"reason_code":"CUSTOMER_NOT_REACHABLE"}],"next_page":null}
                """);

        ResponseEntity<?> resp = opsQueueController.manualSync();
        assertEquals(200, resp.getStatusCode().value());
        SyncResult res = (SyncResult) resp.getBody();
        assertEquals(50, res.enqueued());
        assertEquals(50, res.fetched());
        assertEquals(50L, pgmqClient.queueDepth(QUEUE));
        verify(tmsClient, times(0)).listNdr("open", 2, 50);
    }

    @Test
    void syncPersistsBatchMetricsAndConsumerDuplicatesIncrementPersistedCount() {
        when(tmsClient.listNdr("open", 1, 50)).thenReturn("""
                {
                  "items": [
                    {
                      "ndr_id": "b-1",
                      "awb": "AWB-BATCH-1",
                      "brand_code": "WAKEFIT",
                      "attempt_no": 1,
                      "reason_code": "CUSTOMER_NOT_REACHABLE"
                    },
                    {
                      "ndr_id": "b-2",
                      "awb": "AWB-BATCH-1",
                      "brand_code": "WAKEFIT",
                      "attempt_no": 1,
                      "reason_code": "CUSTOMER_NOT_REACHABLE"
                    }
                  ],
                  "next_page": null
                }
                """);

        ResponseEntity<?> syncResp = opsQueueController.manualSync();
        assertEquals(200, syncResp.getStatusCode().value());

        QueueSnapshot beforeDrain = queueService.getSnapshot();
        assertNotNull(beforeDrain.lastBatch());
        assertEquals("MANUAL_SYNC", beforeDrain.lastBatch().source());
        assertEquals(2, beforeDrain.lastBatch().fetched());
        assertEquals(2, beforeDrain.lastBatch().enqueued());
        assertEquals(0, beforeDrain.lastBatch().duplicates());
        assertEquals(0L, beforeDrain.totalDuplicates());

        // First drain processes AWB-BATCH-1_1 -> COMPLETED
        assertTrue(queueService.drainOne());
        // Second drain skips duplicate AWB-BATCH-1_1 -> increments ndr_sync_batches.duplicates
        assertTrue(queueService.drainOne());

        QueueSnapshot afterDrain = queueService.getSnapshot();
        assertEquals(1L, afterDrain.counts().get("COMPLETED"));
        assertEquals(0L, afterDrain.counts().get("QUEUED"));
        assertNotNull(afterDrain.lastBatch());
        assertEquals("MANUAL_SYNC", afterDrain.lastBatch().source());
        assertEquals(1, afterDrain.lastBatch().duplicates());
        assertEquals(1L, afterDrain.totalDuplicates());
    }

    @Test
    void exhaustedRetriesDoNotIncrementDuplicateCount() {
        when(ingestionService.ingestNdrCreated(any()))
                .thenThrow(new RuntimeException("Permanent error"));

        queueService.enqueue(new NdrWebhookPayload(
                "evt-exh-1", "AWB-EXH", "Wakefit", "Sam", "9876543213",
                "en", "COD", new BigDecimal("700.00"), 1, "CUSTOMER_NOT_REACHABLE",
                "Exhaust test", "560034", "Bengaluru", "Karnataka"
        ), "WEBHOOK", null);

        for (int attempt = 1; attempt <= 5; attempt++) {
            assertTrue(queueService.drainOne());
            testClock.advance(Duration.ofSeconds(31));
        }

        // Enqueue one more message after FAILED retries exhausted (readCt=1 < maxRetries, retries normally -> still not dup)
        assertEquals(0L, queueService.getSnapshot().totalDuplicates());
        assertEquals(0L, syncBatchRepo.count());
    }

    @Test
    void webhookDuplicateCreatesPersistedBatchRowWhenNoneExists() {
        NdrWebhookPayload payload = new NdrWebhookPayload(
                "evt-wh-1", "AWB-WH-DUP", "Wakefit", "Aarav", "9876543210",
                "en", "COD", new BigDecimal("1000.00"), 1, "CUSTOMER_NOT_REACHABLE",
                "First", "560034", "Bengaluru", "Karnataka"
        );
        queueService.enqueue(payload, "WEBHOOK", null);
        queueService.enqueue(payload, "WEBHOOK", null);

        assertTrue(queueService.drainOne());
        assertTrue(queueService.drainOne());

        QueueSnapshot snap = queueService.getSnapshot();
        assertNotNull(snap.lastBatch());
        assertEquals("WEBHOOK", snap.lastBatch().source());
        assertEquals(0, snap.lastBatch().fetched());
        assertEquals(0, snap.lastBatch().enqueued());
        assertEquals(1, snap.lastBatch().duplicates());
        assertEquals(1L, snap.totalDuplicates());
    }
}
