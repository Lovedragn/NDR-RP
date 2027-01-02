package com.dellivery.ndr.sse;

import com.dellivery.ndr.auth.AdminAuthService;
import com.dellivery.ndr.entity.OpsUser;
import com.dellivery.ndr.queue.InMemoryPgmqClient;
import com.dellivery.ndr.repository.NdrEventLogRepository;
import com.dellivery.ndr.repository.OpsUserRepository;
import com.dellivery.ndr.repository.QueueControlRepository;
import com.dellivery.ndr.service.NdrIngestionService;
import com.dellivery.ndr.service.NdrIngestionService.IngestionResult;
import com.dellivery.ndr.service.NdrIngestionService.NdrWebhookPayload;
import com.dellivery.ndr.service.NdrQueueService;
import com.dellivery.ndr.service.NdrQueueService.EnqueueCandidate;
import com.dellivery.ndr.service.NdrQueueService.QueueSnapshot;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpHeaders;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class QueueSseIntegrationTest {

    @TestConfiguration
    static class RecordingListenerConfig {
        @Bean
        RecordingQueueListener recordingQueueListener() {
            return new RecordingQueueListener();
        }
    }

    static class RecordingQueueListener {
        final List<String> reasons = new CopyOnWriteArrayList<>();

        @EventListener(QueueChangedEvent.class)
        void onQueueChanged(QueueChangedEvent event) {
            reasons.add(event.reason());
        }

        void clear() {
            reasons.clear();
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AdminAuthService authService;

    @Autowired
    private OpsUserRepository opsUserRepo;

    @Autowired
    private NdrQueueService queueService;

    @Autowired
    private InMemoryPgmqClient pgmqClient;

    @Autowired
    private NdrEventLogRepository eventLogRepo;

    @Autowired
    private QueueControlRepository controlRepo;

    @Autowired
    private RecordingQueueListener listener;

    @MockitoBean
    private NdrIngestionService ingestionService;

    private String bearerToken;

    @BeforeEach
    void setUp() {
        reset(ingestionService);
        pgmqClient.reset();
        eventLogRepo.deleteAll();
        controlRepo.deleteAll();
        listener.clear();

        if (!opsUserRepo.existsById("sse-admin@dellivery.demo")) {
            opsUserRepo.save(new OpsUser(
                    "sse-admin@dellivery.demo",
                    new BCryptPasswordEncoder(4).encode("pass123"),
                    "SSE Test Admin",
                    "ADMIN",
                    true
            ));
        }
        bearerToken = authService.authenticate("sse-admin@dellivery.demo", "pass123")
                .orElseThrow()
                .token();
    }

    private static NdrWebhookPayload payload(String awb, int attemptNo) {
        return new NdrWebhookPayload(
                "evt-" + awb + "-" + attemptNo,
                awb,
                "Wakefit",
                "Dev",
                "9876543210",
                "en",
                "COD",
                new BigDecimal("999.00"),
                attemptNo,
                "DOOR_LOCKED",
                "Door locked",
                "560034",
                "Bengaluru",
                "Karnataka"
        );
    }

    @Test
    void sseTicketRequiresBearerAuthAndStreamBypassesBearerForSingleUseTicket() throws Exception {
        // Unauthenticated ticket request fails with 401
        mockMvc.perform(post("/v1/ops/sse/ticket"))
                .andExpect(status().isUnauthorized());

        // Authenticated ticket request succeeds with opaque 30s ticket
        MvcResult ticketResult = mockMvc.perform(post("/v1/ops/sse/ticket")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearerToken))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode json = objectMapper.readTree(ticketResult.getResponse().getContentAsString());
        String ticket = json.get("ticket").asText();
        assertEquals(30L, json.get("expiresInSeconds").asLong());
        assertFalse(ticket.contains(bearerToken));

        // Stream opens with NO Authorization header using the single-use ticket
        mockMvc.perform(get("/v1/ops/stream").param("ticket", ticket))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-cache"))
                .andExpect(header().string("X-Accel-Buffering", "no"));

        // Replaying the same ticket is rejected with 401
        mockMvc.perform(get("/v1/ops/stream").param("ticket", ticket))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-cache"))
                .andExpect(header().string("X-Accel-Buffering", "no"));
    }

    @Test
    void queueTransitionsEmitNotificationsAndDuplicatesOrRetriesDoNotInflateCounters() {
        when(ingestionService.ingestNdrCreated(any()))
                .thenThrow(new RuntimeException("transient failure"))
                .thenReturn(new IngestionResult(false, "AWB-SSE-1", 1L, "WAITING_FOR_CUSTOMER", "ok"));

        // Enqueue + batch enqueue + pause toggle
        queueService.enqueue(payload("AWB-SSE-1", 1), "WEBHOOK", null);
        queueService.enqueueBatch(List.of(new EnqueueCandidate(payload("AWB-SSE-1", 1), null)), "POLL", 5);
        queueService.setPaused(true);
        assertTrue(queueService.isPaused());
        queueService.setPaused(false);

        assertTrue(listener.reasons.contains("enqueue"));
        assertTrue(listener.reasons.contains("enqueue_batch"));
        assertTrue(listener.reasons.contains("pause_toggle"));

        listener.clear();

        // First drain fails -> claims + marks FAILED (not inflated)
        assertTrue(queueService.drainOne());
        assertTrue(listener.reasons.contains("worker_claim"));
        assertTrue(listener.reasons.contains("worker_failed"));
        QueueSnapshot afterFail = queueService.getSnapshot();
        assertEquals(1L, afterFail.counts().get("FAILED"));
        assertEquals(0L, afterFail.counts().get("COMPLETED"));

        // Second message is same event_key: retries and succeeds -> flips FAILED -> COMPLETED (count = 1, not 2)
        listener.clear();
        assertTrue(queueService.drainOne());
        assertTrue(listener.reasons.contains("worker_claim"));
        assertTrue(listener.reasons.contains("worker_completed"));

        QueueSnapshot afterRetrySuccess = queueService.getSnapshot();
        assertEquals(0L, afterRetrySuccess.counts().get("FAILED"));
        assertEquals(1L, afterRetrySuccess.counts().get("COMPLETED"));
        assertEquals(1L, afterRetrySuccess.counts().get("SENT"));

        // Third message is duplicate of COMPLETED event -> skipped & deleted, counters unchanged
        queueService.enqueue(payload("AWB-SSE-1", 1), "WEBHOOK", null);
        assertEquals(2L, queueService.getSnapshot().counts().get("QUEUED"));
        listener.clear();
        assertTrue(queueService.drainOne());
        assertTrue(listener.reasons.contains("skip_duplicate"));

        QueueSnapshot afterDuplicate = queueService.getSnapshot();
        // Original msgId=1 remains in pgmq awaiting visibility timeout; duplicate msgId=3 was deleted
        assertEquals(1L, afterDuplicate.counts().get("QUEUED"));
        assertEquals(0L, afterDuplicate.counts().get("FAILED"));
        assertEquals(1L, afterDuplicate.counts().get("COMPLETED"));
    }
}
