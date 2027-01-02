package com.dellivery.ndr.sse;

import com.dellivery.ndr.service.NdrQueueService;
import com.dellivery.ndr.service.NdrQueueService.QueueSnapshot;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Clock;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/**
 * Manages authenticated operator SSE streams with:
 * - Shared cached queue snapshot (DB hit only when cache is empty or invalidated by a mutation)
 * - Zero-DB heartbeats every 15 seconds
 * - Bounded broadcast queue (capacity 64) drained by a background dispatcher thread
 * - Non-blocking 250ms debounce coalescing for live queue snapshot pushes
 */
@Slf4j
@Service
public class OpsSseService implements SmartLifecycle {

    public static final int DEFAULT_QUEUE_CAPACITY = 64;
    public static final long DEFAULT_DEBOUNCE_MS = 250L;
    public static final long DEFAULT_HEARTBEAT_INTERVAL_MS = 15_000L;

    public static final String EVENT_QUEUE_SNAPSHOT = "queue.snapshot";
    public static final String EVENT_HEARTBEAT = "heartbeat";

    private final Supplier<QueueSnapshot> snapshotSupplier;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final int queueCapacity;
    private final long debounceMs;
    private final long heartbeatIntervalMs;
    private final Supplier<SseEmitter> emitterFactory;

    private final Set<SseEmitter> clients = ConcurrentHashMap.newKeySet();
    private final ArrayBlockingQueue<BroadcastEvent> eventQueue;
    private final AtomicReference<CachedSnapshot> cachedSnapshot = new AtomicReference<>();
    private final Object cacheLock = new Object();
    private final AtomicBoolean dirty = new AtomicBoolean(false);
    private final AtomicBoolean running = new AtomicBoolean(false);

    private volatile ScheduledExecutorService scheduler;
    private volatile Thread dispatcherThread;

    @Autowired
    public OpsSseService(NdrQueueService queueService, ObjectMapper objectMapper, Clock clock) {
        this(
                queueService::getSnapshot,
                objectMapper,
                clock,
                DEFAULT_QUEUE_CAPACITY,
                DEFAULT_DEBOUNCE_MS,
                DEFAULT_HEARTBEAT_INTERVAL_MS,
                () -> new SseEmitter(0L)
        );
    }

    OpsSseService(
            Supplier<QueueSnapshot> snapshotSupplier,
            ObjectMapper objectMapper,
            Clock clock,
            int queueCapacity,
            long debounceMs,
            long heartbeatIntervalMs,
            Supplier<SseEmitter> emitterFactory
    ) {
        this.snapshotSupplier = snapshotSupplier;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.queueCapacity = Math.max(1, queueCapacity);
        this.debounceMs = Math.max(0L, debounceMs);
        this.heartbeatIntervalMs = Math.max(50L, heartbeatIntervalMs);
        this.emitterFactory = emitterFactory;
        this.eventQueue = new ArrayBlockingQueue<>(this.queueCapacity);
    }

    @Override
    public void start() {
        if (!running.compareAndSet(false, true)) {
            return;
        }
        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "ops-sse-scheduler");
            t.setDaemon(true);
            return t;
        });
        dispatcherThread = Thread.ofPlatform().daemon(true).name("ops-sse-dispatcher").start(this::runDispatcherLoop);
        scheduler.scheduleAtFixedRate(
                this::enqueueHeartbeatSafely,
                heartbeatIntervalMs,
                heartbeatIntervalMs,
                TimeUnit.MILLISECONDS
        );
        log.info("[SSE] Started OpsSseService (capacity={} debounceMs={} heartbeatMs={})",
                queueCapacity, debounceMs, heartbeatIntervalMs);
    }

    @Override
    public void stop() {
        if (!running.compareAndSet(true, false)) {
            return;
        }
        if (scheduler != null) {
            scheduler.shutdownNow();
            scheduler = null;
        }
        if (dispatcherThread != null) {
            dispatcherThread.interrupt();
            dispatcherThread = null;
        }
        for (SseEmitter emitter : clients) {
            evictClient(emitter, null);
        }
        log.info("[SSE] Stopped OpsSseService");
    }

    @Override
    public boolean isRunning() {
        return running.get();
    }

    @Override
    public int getPhase() {
        return Integer.MAX_VALUE - 10;
    }

    /**
     * Opens a new SSE subscription and immediately sends the shared cached queue snapshot.
     * Hits the database only when no cached snapshot is available.
     */
    public SseEmitter subscribe() {
        SseEmitter emitter = emitterFactory.get();
        emitter.onCompletion(() -> clients.remove(emitter));
        emitter.onTimeout(() -> evictClient(emitter, null));
        emitter.onError(ex -> evictClient(emitter, null));

        try {
            CachedSnapshot snapshot = getOrLoadCachedSnapshot();
            emitter.send(SseEmitter.event()
                    .name(EVENT_QUEUE_SNAPSHOT)
                    .data(snapshot.json(), MediaType.APPLICATION_JSON));
            clients.add(emitter);
            log.debug("[SSE] Client subscribed (activeClients={})", clients.size());
        } catch (Exception ex) {
            log.warn("[SSE] Failed to send initial snapshot to new client: {}", ex.getMessage());
            evictClient(emitter, ex);
        }
        return emitter;
    }

    @EventListener(QueueChangedEvent.class)
    public void onQueueChanged(QueueChangedEvent event) {
        notifyQueueChanged();
    }

    /**
     * Non-blocking dirty signal. Rapid bursts within {@code debounceMs} (default 250ms)
     * coalesce into a single snapshot computation, serialization, and broadcast.
     */
    public void notifyQueueChanged() {
        try {
            if (!dirty.compareAndSet(false, true)) {
                return;
            }
            ScheduledExecutorService activeScheduler = this.scheduler;
            if (activeScheduler == null || activeScheduler.isShutdown()) {
                // Service not started (e.g. unit test without lifecycle): just invalidate cache
                dirty.set(false);
                cachedSnapshot.set(null);
                return;
            }
            activeScheduler.schedule(this::flushQueueSnapshotSafely, debounceMs, TimeUnit.MILLISECONDS);
        } catch (Exception ex) {
            dirty.set(false);
            log.warn("[SSE] Failed to schedule debounced queue snapshot refresh: {}", ex.getMessage());
        }
    }

    private void flushQueueSnapshotSafely() {
        dirty.set(false);
        try {
            if (clients.isEmpty()) {
                // No active listeners: drop stale cache without executing a DB query while idle.
                cachedSnapshot.set(null);
                return;
            }
            CachedSnapshot fresh = computeAndCacheSnapshot();
            enqueueBroadcast(EVENT_QUEUE_SNAPSHOT, fresh.json());
        } catch (Exception ex) {
            log.warn("[SSE] Failed to refresh queue snapshot for broadcast: {}", ex.getMessage());
        }
    }

    private void enqueueHeartbeatSafely() {
        try {
            if (clients.isEmpty()) {
                return;
            }
            String payload = "{\"ts\":\"" + clock.instant() + "\"}";
            enqueueBroadcast(EVENT_HEARTBEAT, payload);
        } catch (Exception ex) {
            log.warn("[SSE] Failed to enqueue heartbeat: {}", ex.getMessage());
        }
    }

    /**
     * Non-blocking offer into the bounded event queue (capacity 64).
     * Returns false and drops the event if the queue is saturated.
     */
    public boolean enqueueBroadcast(String eventName, String jsonPayload) {
        boolean accepted = eventQueue.offer(new BroadcastEvent(eventName, jsonPayload));
        if (!accepted) {
            log.warn("[SSE] Broadcast queue full (capacity={}); dropping event={}", queueCapacity, eventName);
        }
        return accepted;
    }

    CachedSnapshot getOrLoadCachedSnapshot() {
        CachedSnapshot existing = cachedSnapshot.get();
        if (existing != null) {
            return existing;
        }
        synchronized (cacheLock) {
            existing = cachedSnapshot.get();
            if (existing != null) {
                return existing;
            }
            return computeAndCacheSnapshot();
        }
    }

    private CachedSnapshot computeAndCacheSnapshot() {
        QueueSnapshot snapshot = snapshotSupplier.get();
        String json = serialize(snapshot);
        CachedSnapshot cached = new CachedSnapshot(snapshot, json);
        cachedSnapshot.set(cached);
        return cached;
    }

    private String serialize(QueueSnapshot snapshot) {
        try {
            return objectMapper.writeValueAsString(snapshot);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize QueueSnapshot for SSE", ex);
        }
    }

    private void runDispatcherLoop() {
        while (running.get() && !Thread.currentThread().isInterrupted()) {
            try {
                BroadcastEvent event = eventQueue.take();
                dispatchToClients(event);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception ex) {
                log.warn("[SSE] Unexpected dispatcher error: {}", ex.getMessage());
            }
        }
    }

    void dispatchToClients(BroadcastEvent event) {
        for (SseEmitter emitter : clients) {
            try {
                emitter.send(SseEmitter.event()
                        .name(event.name())
                        .data(event.jsonPayload(), MediaType.APPLICATION_JSON));
            } catch (Exception ex) {
                log.debug("[SSE] Evicting failed/slow client emitter: {}", ex.getMessage());
                evictClient(emitter, ex);
            }
        }
    }

    private void evictClient(SseEmitter emitter, Throwable cause) {
        clients.remove(emitter);
        try {
            if (cause != null) {
                emitter.completeWithError(cause);
            } else {
                emitter.complete();
            }
        } catch (Exception ignored) {
            // Best-effort cleanup for disconnected/broken emitters.
        }
    }

    int activeClientCount() {
        return clients.size();
    }

    int queuedEventCount() {
        return eventQueue.size();
    }

    int queueCapacity() {
        return queueCapacity;
    }

    record CachedSnapshot(QueueSnapshot snapshot, String json) {}

    record BroadcastEvent(String name, String jsonPayload) {}
}
