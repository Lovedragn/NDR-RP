package com.dellivery.ndr.service;

import com.dellivery.ndr.api.OpsQueueController;
import com.dellivery.ndr.api.WebhookController;
import com.dellivery.ndr.auth.AdminAuthService;
import com.dellivery.ndr.domain.entity.NdrQueueEntry;
import com.dellivery.ndr.domain.entity.OpsUser;
import com.dellivery.ndr.repository.NdrQueueRepository;
import com.dellivery.ndr.repository.OpsUserRepository;
import com.dellivery.ndr.repository.QueueControlRepository;
import com.dellivery.ndr.service.NdrIngestionService.IngestionResult;
import com.dellivery.ndr.service.NdrIngestionService.NdrWebhookPayload;
import com.dellivery.ndr.service.NdrQueueService.EnqueueResult;
import com.dellivery.ndr.service.NdrQueueService.QueueSnapshot;
import com.dellivery.ndr.service.TmsPollingService.SyncResult;
import com.dellivery.ndr.tms.TmsClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.client.HttpClientErrorException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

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

    @Autowired
    private WebhookController webhookController;

    @Autowired
    private OpsQueueController opsQueueController;

    @Autowired
    private NdrQueueService queueService;

    @Autowired
    private NdrQueueRepository queueRepo;

    @Autowired
    private QueueControlRepository controlRepo;

    @Autowired
    private AdminAuthService authService;

    @Autowired
    private OpsUserRepository opsUserRepo;

    @MockitoBean
    private TmsClient tmsClient;

    @MockitoBean
    private NdrIngestionService ingestionService;

    private String authHeader;

    @BeforeEach
    void setUp() {
        queueRepo.deleteAll();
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
        authHeader = "Bearer " + authService.authenticate("admin@dellivery.demo", "demo-admin-2026")
                .orElseThrow().token();
        when(ingestionService.ingestNdrCreated(any()))
                .thenReturn(new IngestionResult(false, "AWB-OK", 1L, "WAITING_FOR_CUSTOMER", "Starter sent"));
    }

    @Test
    void webhookReturns202AndDeduplicatesUsingFallbackChain() {
        NdrWebhookPayload withEventId = new NdrWebhookPayload(
                "evt-100", "AWB-100", "WAKEFIT", "Wakefit", "Aarav", "9876543210",
                "en", "COD", new BigDecimal("1000.00"), 1, "CUSTOMER_UNAVAILABLE",
                "No answer", "560034", "Bengaluru", "Karnataka"
        );

        ResponseEntity<EnqueueResult> first = webhookController.onNdrCreated(withEventId);
        assertEquals(202, first.getStatusCode().value());
        assertTrue(first.getBody().queued());
        assertEquals("queued", first.getBody().status());
        assertEquals("evt-100", first.getBody().dedupKey());

        ResponseEntity<EnqueueResult> dup = webhookController.onNdrCreated(withEventId);
        assertEquals(202, dup.getStatusCode().value());
        assertFalse(dup.getBody().queued());
        assertEquals("duplicate", dup.getBody().status());

        // Fallback to ndr_id via WebhookController when event_id is blank
        WebhookController.NdrWebhookRequest reqWithNdrId = new WebhookController.NdrWebhookRequest(
                null, "ndr-wh-777", "AWB-101", "BOAT", "boAt", "Riya", "9876543211",
                "en", "COD", new BigDecimal("500.00"), 1, "ADDRESS_ISSUE",
                "Bad address", "560034", "Bengaluru", "Karnataka"
        );
        ResponseEntity<EnqueueResult> whNdrFirst = webhookController.onNdrCreated(reqWithNdrId);
        ResponseEntity<EnqueueResult> whNdrDup = webhookController.onNdrCreated(reqWithNdrId);
        assertEquals(202, whNdrFirst.getStatusCode().value());
        assertTrue(whNdrFirst.getBody().queued());
        assertFalse(whNdrDup.getBody().queued());
        assertEquals("ndr-wh-777", whNdrFirst.getBody().dedupKey());

        // Fallback to ndr_id when event_id is blank
        NdrWebhookPayload noEventId = new NdrWebhookPayload(
                null, "AWB-101", "BOAT", "boAt", "Riya", "9876543211",
                "en", "COD", new BigDecimal("500.00"), 1, "ADDRESS_ISSUE",
                "Bad address", "560034", "Bengaluru", "Karnataka"
        );
        EnqueueResult ndrIdFirst = queueService.enqueue(noEventId, "POLL", "ndr-999");
        EnqueueResult ndrIdDup = queueService.enqueue(noEventId, "MANUAL_SYNC", "ndr-999");
        assertTrue(ndrIdFirst.queued());
        assertFalse(ndrIdDup.queued());
        assertEquals("ndr-999", ndrIdFirst.dedupKey());

        // Fallback to awb:attempt_no:reason_code when both event_id and ndr_id are blank
        EnqueueResult fallbackFirst = queueService.enqueue(noEventId, "WEBHOOK", null);
        EnqueueResult fallbackDup = queueService.enqueue(noEventId, "WEBHOOK", " ");
        assertTrue(fallbackFirst.queued());
        assertFalse(fallbackDup.queued());
        assertEquals("AWB-101:1:ADDRESS_ISSUE", fallbackFirst.dedupKey());

        // New attempt on same AWB enqueues normally
        NdrWebhookPayload attempt2 = new NdrWebhookPayload(
                null, "AWB-101", "BOAT", "boAt", "Riya", "9876543211",
                "en", "COD", new BigDecimal("500.00"), 2, "ADDRESS_ISSUE",
                "Second attempt", "560034", "Bengaluru", "Karnataka"
        );
        EnqueueResult attempt2Res = queueService.enqueue(attempt2, "WEBHOOK", null);
        assertTrue(attempt2Res.queued());
        assertEquals("AWB-101:2:ADDRESS_ISSUE", attempt2Res.dedupKey());

        // Missing or legacy reason_code normalizes to OTHERS_REASON in dedup key and stored queue row
        NdrWebhookPayload legacyReason = new NdrWebhookPayload(
                null, "AWB-102", "BOAT", "boAt", "Riya", "9876543211",
                "en", "COD", new BigDecimal("500.00"), 1, "CUSTOMER_UNAVAILABLE",
                "Legacy alias", "560034", "Bengaluru", "Karnataka"
        );
        EnqueueResult legacyRes = queueService.enqueue(legacyReason, "WEBHOOK", null);
        assertTrue(legacyRes.queued());
        assertEquals("AWB-102:1:OTHERS_REASON", legacyRes.dedupKey());
        assertEquals("OTHERS_REASON", queueRepo.findByDedupKey("AWB-102:1:OTHERS_REASON").orElseThrow().getReasonCode());
    }

    @Test
    @SuppressWarnings("unchecked")
    void pauseStopsDrainingAndSnapshotReflectsState() {
        NdrWebhookPayload payload = new NdrWebhookPayload(
                "evt-pause-1", "AWB-PAUSE", "WAKEFIT", "Wakefit", "Dev", "9876543212",
                "en", "COD", new BigDecimal("999.00"), 1, "CUSTOMER_UNAVAILABLE",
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
        assertTrue(snap.paused());
        assertEquals(2, snap.workerThreads());
        assertEquals(1L, snap.counts().get("QUEUED"));
        assertEquals(1, snap.activeItems().size());

        // Resume and drain
        opsQueueController.togglePause(Map.of("paused", false));
        assertTrue(queueService.drainOne());
        verify(ingestionService, times(1)).ingestNdrCreated(any());

        QueueSnapshot afterDrain = queueService.getSnapshot();
        assertEquals(0L, afterDrain.counts().get("QUEUED"));
        assertEquals(1L, afterDrain.counts().get("SENT"));
        assertEquals(1, afterDrain.recentSentIds().size());
    }

    @Test
    void manualSyncEnqueuesFromTmsClientAndDeduplicates() {
        when(tmsClient.listNdr("open", 1, 50)).thenReturn("""
                {
                  "items": [
                    {
                      "ndr_id": "tms-ndr-1",
                      "awb": "AWB-SYNC-1",
                      "brand_code": "SNITCH",
                      "attempt_no": 1,
                      "reason_code": "CUSTOMER_UNAVAILABLE"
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

        ResponseEntity<?> secondSync = opsQueueController.manualSync();
        assertEquals(200, secondSync.getStatusCode().value());
        SyncResult res2 = (SyncResult) secondSync.getBody();
        assertEquals(2, res2.fetched());
        assertEquals(0, res2.enqueued());
        assertEquals(2, res2.duplicates());
    }

    @Test
    void retriesUpToThreeTimesThenMarksFailed() {
        when(ingestionService.ingestNdrCreated(any()))
                .thenThrow(new RuntimeException("Downstream boom"));

        queueService.enqueue(new NdrWebhookPayload(
                "evt-fail-1", "AWB-FAIL", "WAKEFIT", "Wakefit", "Sam", "9876543213",
                "en", "COD", new BigDecimal("700.00"), 1, "CUSTOMER_UNAVAILABLE",
                "Retry test", "560034", "Bengaluru", "Karnataka"
        ), "WEBHOOK", null);

        assertTrue(queueService.drainOne());
        NdrQueueEntry after1 = queueRepo.findByDedupKey("evt-fail-1").orElseThrow();
        assertEquals("QUEUED", after1.getStatus());
        assertEquals(1, after1.getRetryCount());

        assertTrue(queueService.drainOne());
        NdrQueueEntry after2 = queueRepo.findByDedupKey("evt-fail-1").orElseThrow();
        assertEquals("QUEUED", after2.getStatus());
        assertEquals(2, after2.getRetryCount());

        assertTrue(queueService.drainOne());
        NdrQueueEntry after3 = queueRepo.findByDedupKey("evt-fail-1").orElseThrow();
        assertEquals("FAILED", after3.getStatus());
        assertEquals(3, after3.getRetryCount());
        assertNotNull(after3.getLastError());
        assertTrue(after3.getLastError().contains("Downstream boom"));
    }

    @Test
    void startupRecoveryResetsStuckProcessingRowsToQueued() {
        NdrQueueEntry stuck = new NdrQueueEntry();
        stuck.setDedupKey("evt-stuck-1");
        stuck.setSource("WEBHOOK");
        stuck.setAwb("AWB-STUCK");
        stuck.setAttemptNo(1);
        stuck.setReasonCode("CUSTOMER_UNAVAILABLE");
        stuck.setBrandCode("WAKEFIT");
        stuck.setPayloadJson("{\"awb\":\"AWB-STUCK\",\"attemptNo\":1}");
        stuck.setStatus("PROCESSING");
        stuck.setCreatedAt(Instant.now());
        stuck.setUpdatedAt(Instant.now());
        queueRepo.save(stuck);

        int resetCount = queueService.resetStuckProcessingRows();
        assertEquals(1, resetCount);

        NdrQueueEntry recovered = queueRepo.findByDedupKey("evt-stuck-1").orElseThrow();
        assertEquals("QUEUED", recovered.getStatus());
    }

    @Test
    void concurrentWorkersProcessEachRowExactlyOnce() throws Exception {
        queueService.enqueue(new NdrWebhookPayload(
                "evt-conc-1", "AWB-CONC-1", "WAKEFIT", "Wakefit", "A", "9876543214",
                "en", "COD", new BigDecimal("500.00"), 1, "CUSTOMER_UNAVAILABLE",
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
        List<NdrQueueEntry> rows = queueRepo.findAll();
        assertEquals(1, rows.size());
        assertEquals("SENT", rows.get(0).getStatus());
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
                    .append("\",\"attempt_no\":1,\"reason_code\":\"CUSTOMER_UNAVAILABLE\"}");
        }
        p1.append("],\"next_page\":2}");

        when(tmsClient.listNdr("open", 1, 50)).thenReturn(p1.toString());
        when(tmsClient.listNdr("open", 2, 50)).thenReturn("""
                {"items":[{"ndr_id":"cap-51","awb":"AWB-CAP-51","attempt_no":1,"reason_code":"CUSTOMER_UNAVAILABLE"}],"next_page":null}
                """);

        ResponseEntity<?> resp = opsQueueController.manualSync();
        assertEquals(200, resp.getStatusCode().value());
        SyncResult res = (SyncResult) resp.getBody();
        assertEquals(50, res.enqueued());
        assertEquals(50, res.fetched());
        verify(tmsClient, times(0)).listNdr("open", 2, 50);
    }
}
