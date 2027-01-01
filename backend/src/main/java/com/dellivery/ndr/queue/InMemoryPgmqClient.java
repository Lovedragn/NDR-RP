package com.dellivery.ndr.queue;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Thread-safe in-memory fake of {@link PgmqClient} for H2 / {@code test} profile tests.
 */
@Component
@Profile("test")
public class InMemoryPgmqClient implements PgmqClient {

    private final Clock clock;
    private final Map<String, QueueState> queues = new ConcurrentHashMap<>();

    @Autowired
    public InMemoryPgmqClient(Clock clock) {
        this.clock = clock;
    }

    @Override
    public long send(String queueName, String messageJson) {
        QueueState state = stateFor(queueName);
        synchronized (state) {
            long msgId = state.sequence.incrementAndGet();
            Instant now = clock.instant();
            state.active.put(msgId, new PgmqMessage(msgId, 0, now, now, messageJson));
            return msgId;
        }
    }

    @Override
    public List<Long> sendBatch(String queueName, List<String> messagesJson) {
        if (messagesJson == null || messagesJson.isEmpty()) {
            return List.of();
        }
        QueueState state = stateFor(queueName);
        synchronized (state) {
            Instant now = clock.instant();
            List<Long> ids = new ArrayList<>(messagesJson.size());
            for (String json : messagesJson) {
                long msgId = state.sequence.incrementAndGet();
                state.active.put(msgId, new PgmqMessage(msgId, 0, now, now, json));
                ids.add(msgId);
            }
            return ids;
        }
    }

    @Override
    public List<PgmqMessage> read(String queueName, int visibilityTimeoutSeconds, int quantity) {
        if (quantity <= 0) {
            return List.of();
        }
        QueueState state = stateFor(queueName);
        synchronized (state) {
            Instant now = clock.instant();
            Instant newVt = now.plus(Duration.ofSeconds(Math.max(0, visibilityTimeoutSeconds)));
            List<PgmqMessage> result = new ArrayList<>(Math.min(quantity, state.active.size()));
            for (Map.Entry<Long, PgmqMessage> entry : state.active.entrySet()) {
                if (result.size() >= quantity) {
                    break;
                }
                PgmqMessage msg = entry.getValue();
                if (!msg.vt().isAfter(now)) {
                    PgmqMessage updated = new PgmqMessage(
                            msg.msgId(),
                            msg.readCt() + 1,
                            msg.enqueuedAt(),
                            newVt,
                            msg.message()
                    );
                    entry.setValue(updated);
                    result.add(updated);
                }
            }
            return result;
        }
    }

    @Override
    public boolean archive(String queueName, long msgId) {
        QueueState state = stateFor(queueName);
        synchronized (state) {
            PgmqMessage removed = state.active.remove(msgId);
            if (removed == null) {
                return false;
            }
            state.archive.put(msgId, removed);
            return true;
        }
    }

    @Override
    public boolean delete(String queueName, long msgId) {
        QueueState state = stateFor(queueName);
        synchronized (state) {
            return state.active.remove(msgId) != null;
        }
    }

    @Override
    public long moveToDlq(String sourceQueue, String dlqQueue, long msgId, String dlqMessageJson) {
        PgmqClient.validateQueueName(sourceQueue);
        PgmqClient.validateQueueName(dlqQueue);
        if (!archive(sourceQueue, msgId)) {
            throw new IllegalStateException(
                    "Cannot move missing or already archived msg_id=" + msgId + " from queue " + sourceQueue
            );
        }
        return send(dlqQueue, dlqMessageJson);
    }

    @Override
    public List<PgmqMessage> peekQueue(String queueName, int limit) {
        QueueState state = stateFor(queueName);
        synchronized (state) {
            return state.active.values().stream()
                    .limit(Math.max(1, limit))
                    .toList();
        }
    }

    @Override
    public List<PgmqMessage> listArchive(String queueName, int limit) {
        QueueState state = stateFor(queueName);
        synchronized (state) {
            return state.archive.descendingMap().values().stream()
                    .limit(Math.max(1, limit))
                    .toList();
        }
    }

    @Override
    public long queueDepth(String queueName) {
        QueueState state = stateFor(queueName);
        synchronized (state) {
            return state.active.size();
        }
    }

    @Override
    public long archiveDepth(String queueName) {
        QueueState state = stateFor(queueName);
        synchronized (state) {
            return state.archive.size();
        }
    }

    /**
     * Clears all in-memory queues and archives (for test isolation between cases).
     */
    public void reset() {
        queues.clear();
    }

    private QueueState stateFor(String queueName) {
        PgmqClient.validateQueueName(queueName);
        return queues.computeIfAbsent(queueName, ignored -> new QueueState());
    }

    private static final class QueueState {
        private final AtomicLong sequence = new AtomicLong(0);
        private final NavigableMap<Long, PgmqMessage> active = new TreeMap<>();
        private final NavigableMap<Long, PgmqMessage> archive = new TreeMap<>();
    }
}
