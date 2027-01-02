package com.dellivery.ndr.sse;

import com.dellivery.ndr.sse.SseTicketService.TicketResponse;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SseTicketServiceTest {

    static class MutableClock extends Clock {
        private final AtomicReference<Instant> current;

        MutableClock(Instant start) {
            this.current = new AtomicReference<>(start);
        }

        void advance(Duration duration) {
            current.updateAndGet(t -> t.plus(duration));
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

    @Test
    void issuesOpaqueTicketWith30SecondTtlAndAllowsSingleConsumption() {
        MutableClock clock = new MutableClock(Instant.parse("2027-01-01T00:00:00Z"));
        SseTicketService service = new SseTicketService(clock);

        TicketResponse t1 = service.issueTicket("Admin@Dellivery.Demo");
        TicketResponse t2 = service.issueTicket("Admin@Dellivery.Demo");

        assertEquals(30L, t1.expiresInSeconds());
        assertEquals(Instant.parse("2027-01-01T00:00:30Z"), t1.expiresAt());
        assertNotEquals(t1.ticket(), t2.ticket());
        assertFalse(t1.ticket().contains("admin"));
        assertFalse(t1.ticket().contains("."));

        // First consume succeeds
        Optional<String> principal = service.consumeTicket(t1.ticket());
        assertTrue(principal.isPresent());
        assertEquals("admin@dellivery.demo", principal.get());

        // Replay is rejected
        assertTrue(service.consumeTicket(t1.ticket()).isEmpty());
    }

    @Test
    void rejectsExpiredTicketAtAndAfterTtlBoundary() {
        MutableClock clock = new MutableClock(Instant.parse("2027-01-01T00:00:00Z"));
        SseTicketService service = new SseTicketService(clock);

        TicketResponse issued = service.issueTicket("ops@dellivery.demo");
        clock.advance(Duration.ofSeconds(30));

        assertTrue(service.consumeTicket(issued.ticket()).isEmpty());
    }

    @Test
    void rejectsBlankOrUnknownTicket() {
        MutableClock clock = new MutableClock(Instant.parse("2027-01-01T00:00:00Z"));
        SseTicketService service = new SseTicketService(clock);

        assertTrue(service.consumeTicket(null).isEmpty());
        assertTrue(service.consumeTicket("   ").isEmpty());
        assertTrue(service.consumeTicket("does-not-exist").isEmpty());
    }

    @Test
    void allowsExactlyOneConsumerUnderConcurrentReplay() throws Exception {
        MutableClock clock = new MutableClock(Instant.parse("2027-01-01T00:00:00Z"));
        SseTicketService service = new SseTicketService(clock);
        TicketResponse issued = service.issueTicket("ops@dellivery.demo");

        int threads = 8;
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        AtomicInteger successes = new AtomicInteger();

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < threads; i++) {
                executor.submit(() -> {
                    try {
                        start.await();
                        if (service.consumeTicket(issued.ticket()).isPresent()) {
                            successes.incrementAndGet();
                        }
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                    } finally {
                        done.countDown();
                    }
                });
            }
            start.countDown();
            done.await();
        }

        assertEquals(1, successes.get());
    }
}
