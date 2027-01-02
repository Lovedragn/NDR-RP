package com.dellivery.ndr.sse;

import com.dellivery.ndr.service.NdrQueueService.QueueSnapshot;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpsSseServiceTest {

    private OpsSseService service;

    @AfterEach
    void tearDown() {
        if (service != null) {
            service.stop();
        }
    }

    static class RecordingSseEmitter extends SseEmitter {
        final List<String> sentNames = new CopyOnWriteArrayList<>();
        final List<String> sentPayloads = new CopyOnWriteArrayList<>();
        final AtomicBoolean completed = new AtomicBoolean(false);
        final AtomicBoolean failNext = new AtomicBoolean(false);
        final AtomicInteger sendCount = new AtomicInteger();
        final CountDownLatch receivedLatch;
        final CountDownLatch completedLatch = new CountDownLatch(1);

        RecordingSseEmitter() {
            this(new CountDownLatch(1));
        }

        RecordingSseEmitter(CountDownLatch receivedLatch) {
            super(0L);
            this.receivedLatch = receivedLatch;
        }

        @Override
        public void send(SseEventBuilder builder) throws IOException {
            if (failNext.get()) {
                throw new IOException("broken pipe");
            }
            StringBuilder sb = new StringBuilder();
            String eventName = null;
            for (var part : builder.build()) {
                String data = String.valueOf(part.getData());
                if (data.startsWith("event:")) {
                    int newline = data.indexOf('\n');
                    String raw = newline >= 0
                            ? data.substring("event:".length(), newline)
                            : data.substring("event:".length());
                    eventName = raw.trim();
                }
                sb.append(part.getData());
            }
            if (eventName != null) {
                sentNames.add(eventName);
            }
            sentPayloads.add(sb.toString());
            sendCount.incrementAndGet();
            receivedLatch.countDown();
        }

        @Override
        public void complete() {
            completed.set(true);
            completedLatch.countDown();
            super.complete();
        }

        @Override
        public void completeWithError(Throwable ex) {
            completed.set(true);
            completedLatch.countDown();
            super.completeWithError(ex);
        }
    }

    private static ObjectMapper testObjectMapper() {
        return new ObjectMapper().registerModule(new JavaTimeModule());
    }

    private static QueueSnapshot snapshot(long queued, long completed) {
        return new QueueSnapshot(
                false,
                2,
                Map.of("QUEUED", queued, "PROCESSING", 0L, "COMPLETED", completed, "SENT", completed, "FAILED", 0L),
                List.of(),
                List.of(),
                List.of(),
                null,
                0L
        );
    }

    private static Clock fixedClock() {
        return Clock.fixed(Instant.parse("2027-01-01T00:00:00Z"), ZoneOffset.UTC);
    }

    @Test
    void initialConnectServesSharedCachedSnapshotWithoutDuplicateDbQueries() {
        AtomicInteger dbCalls = new AtomicInteger();
        List<RecordingSseEmitter> emitters = new CopyOnWriteArrayList<>();
        Supplier<QueueSnapshot> supplier = () -> {
            dbCalls.incrementAndGet();
            return snapshot(3, 7);
        };
        service = new OpsSseService(supplier, testObjectMapper(), fixedClock(), 64, 250L, 15_000L, () -> {
            RecordingSseEmitter e = new RecordingSseEmitter();
            emitters.add(e);
            return e;
        });
        service.start();

        service.subscribe();
        service.subscribe();
        service.subscribe();

        assertEquals(1, dbCalls.get());
        assertEquals(3, service.activeClientCount());
        assertEquals(3, emitters.size());
        // Every client got identical initial serialized payload
        assertEquals(emitters.get(0).sentPayloads.getFirst(), emitters.get(1).sentPayloads.getFirst());
        assertEquals(emitters.get(1).sentPayloads.getFirst(), emitters.get(2).sentPayloads.getFirst());
    }

    @Test
    void evictsFailingClientWithoutBlockingHealthyClients() throws Exception {
        CountDownLatch healthySecondEvent = new CountDownLatch(2);
        RecordingSseEmitter failing = new RecordingSseEmitter();
        RecordingSseEmitter healthy = new RecordingSseEmitter(healthySecondEvent);
        AtomicInteger idx = new AtomicInteger();

        service = new OpsSseService(
                () -> snapshot(1, 0),
                testObjectMapper(),
                fixedClock(),
                64,
                250L,
                15_000L,
                () -> idx.getAndIncrement() == 0 ? failing : healthy
        );
        service.start();

        service.subscribe();
        service.subscribe();
        assertEquals(2, service.activeClientCount());

        // Break the first client after connect
        failing.failNext.set(true);

        assertTrue(service.enqueueBroadcast("queue.snapshot", "{\"queued\":2}"));
        assertTrue(healthySecondEvent.await(2, TimeUnit.SECONDS));
        assertTrue(failing.completedLatch.await(2, TimeUnit.SECONDS));

        assertEquals(1, service.activeClientCount());
        assertTrue(failing.completed.get());
        assertFalse(healthy.completed.get());
        assertEquals(2, healthy.sendCount.get());
        assertTrue(healthy.sentPayloads.get(1).contains("{\"queued\":2}"));
    }

    @Test
    void boundedQueueCapacity64DropsWithoutBlockingWhenDispatcherIsNotRunning() {
        service = new OpsSseService(
                () -> snapshot(0, 0),
                testObjectMapper(),
                fixedClock(),
                64,
                250L,
                15_000L,
                RecordingSseEmitter::new
        );
        // Do NOT start dispatcher so queue fills up deterministically
        for (int i = 0; i < 64; i++) {
            assertTrue(service.enqueueBroadcast("heartbeat", "{\"i\":" + i + "}"));
        }
        assertEquals(64, service.queuedEventCount());
        assertFalse(service.enqueueBroadcast("heartbeat", "{\"overflow\":true}"));
        assertEquals(64, service.queuedEventCount());
    }

    @Test
    void heartbeatFiresWithoutExecutingDatabaseQueries() throws Exception {
        AtomicInteger dbCalls = new AtomicInteger();
        CountDownLatch heartbeatLatch = new CountDownLatch(2);
        RecordingSseEmitter emitter = new RecordingSseEmitter(heartbeatLatch);

        service = new OpsSseService(
                () -> {
                    dbCalls.incrementAndGet();
                    return snapshot(0, 0);
                },
                testObjectMapper(),
                fixedClock(),
                64,
                250L,
                80L,
                () -> emitter
        );
        service.start();
        service.subscribe();
        assertEquals(1, dbCalls.get());

        // Wait for at least one heartbeat event
        assertTrue(heartbeatLatch.await(2, TimeUnit.SECONDS));
        assertEquals(1, dbCalls.get(), "Heartbeat must not query the database");
        assertTrue(emitter.sentNames.contains(OpsSseService.EVENT_HEARTBEAT));
        assertFalse(emitter.sentNames.contains(OpsSseService.EVENT_ANALYTICS_DIRTY));
        assertTrue(emitter.sentPayloads.stream().anyMatch(p -> p.contains("2027-01-01T00:00:00Z")));
    }

    @Test
    void broadcastsCoalescedAnalyticsDirtyEventWhenClientsConnected() throws Exception {
        AtomicInteger dbCalls = new AtomicInteger();
        CountDownLatch dirtyLatch = new CountDownLatch(2);
        RecordingSseEmitter emitter = new RecordingSseEmitter(dirtyLatch);

        service = new OpsSseService(
                () -> {
                    dbCalls.incrementAndGet();
                    return snapshot(1, 0);
                },
                testObjectMapper(),
                fixedClock(),
                64,
                80L,
                15_000L,
                () -> emitter
        );
        service.start();
        service.subscribe();
        assertEquals(1, dbCalls.get());

        for (int i = 0; i < 10; i++) {
            service.onAnalyticsDirty(new AnalyticsDirtyEvent(AnalyticsDirtyEvent.Reason.AI_USAGE_LOGGED));
        }

        assertTrue(dirtyLatch.await(2, TimeUnit.SECONDS));
        Thread.sleep(150);

        assertEquals(1, dbCalls.get(), "analytics.dirty must not recompute queue snapshot");
        assertEquals(2, emitter.sendCount.get());
        assertEquals(OpsSseService.EVENT_ANALYTICS_DIRTY, emitter.sentNames.get(1));
        assertTrue(emitter.sentPayloads.get(1).contains("2027-01-01T00:00:00Z"));
    }

    @Test
    void skipsAnalyticsDirtyBroadcastWhenNoClientsConnected() throws Exception {
        service = new OpsSseService(
                () -> snapshot(0, 0),
                testObjectMapper(),
                fixedClock(),
                64,
                40L,
                15_000L,
                RecordingSseEmitter::new
        );
        service.start();

        service.onAnalyticsDirty(new AnalyticsDirtyEvent(AnalyticsDirtyEvent.Reason.NDR_INGESTED));
        Thread.sleep(120);

        assertEquals(0, service.queuedEventCount());
    }

    @Test
    void coalescesRapidQueueChangeBurstsIntoSingleSnapshotBroadcast() throws Exception {
        AtomicInteger dbCalls = new AtomicInteger();
        CountDownLatch client1Latch = new CountDownLatch(2);
        CountDownLatch client2Latch = new CountDownLatch(2);
        RecordingSseEmitter c1 = new RecordingSseEmitter(client1Latch);
        RecordingSseEmitter c2 = new RecordingSseEmitter(client2Latch);
        AtomicInteger idx = new AtomicInteger();

        service = new OpsSseService(
                () -> {
                    int n = dbCalls.incrementAndGet();
                    return snapshot(n, n);
                },
                testObjectMapper(),
                fixedClock(),
                64,
                250L,
                15_000L,
                () -> idx.getAndIncrement() == 0 ? c1 : c2
        );
        service.start();
        service.subscribe();
        service.subscribe();
        assertEquals(1, dbCalls.get());

        // Fire 20 rapid notifications inside 250ms debounce window
        for (int i = 0; i < 20; i++) {
            service.notifyQueueChanged();
        }

        assertTrue(client1Latch.await(2, TimeUnit.SECONDS));
        assertTrue(client2Latch.await(2, TimeUnit.SECONDS));

        // Give a brief window to ensure no extra delayed broadcasts fire
        Thread.sleep(150);

        assertEquals(2, dbCalls.get(), "Rapid burst should coalesce into a single DB snapshot computation");
        assertEquals(2, c1.sendCount.get());
        assertEquals(2, c2.sendCount.get());
        assertEquals(c1.sentPayloads.get(1), c2.sentPayloads.get(1));
    }

    @Test
    void emitsNoQueueSnapshotEventsWhenIdle() throws Exception {
        AtomicInteger dbCalls = new AtomicInteger();
        RecordingSseEmitter emitter = new RecordingSseEmitter();

        service = new OpsSseService(
                () -> {
                    dbCalls.incrementAndGet();
                    return snapshot(0, 0);
                },
                testObjectMapper(),
                fixedClock(),
                64,
                50L,
                15_000L,
                () -> emitter
        );
        service.start();
        service.subscribe();
        assertEquals(1, dbCalls.get());

        Thread.sleep(200);
        assertEquals(1, dbCalls.get());
        assertEquals(1, emitter.sendCount.get());
    }
}
