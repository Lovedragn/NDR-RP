package com.dellivery.ndr.queue;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Seam for interacting with {@code pgmq} queues.
 *
 * <p>Production and local PostgreSQL use {@link JdbcPgmqClient}; H2 tests use
 * {@link InMemoryPgmqClient}.</p>
 */
public interface PgmqClient {

    Pattern SAFE_QUEUE_NAME = Pattern.compile("^[a-zA-Z0-9_]+$");

    static void validateQueueName(String queueName) {
        if (queueName == null || !SAFE_QUEUE_NAME.matcher(queueName).matches()) {
            throw new IllegalArgumentException("Invalid pgmq queue name: " + queueName);
        }
    }

    long send(String queueName, String messageJson);

    List<Long> sendBatch(String queueName, List<String> messagesJson);

    List<PgmqMessage> read(String queueName, int visibilityTimeoutSeconds, int quantity);

    boolean archive(String queueName, long msgId);

    boolean delete(String queueName, long msgId);

    long moveToDlq(String sourceQueue, String dlqQueue, long msgId, String dlqMessageJson);

    List<PgmqMessage> peekQueue(String queueName, int limit);

    List<PgmqMessage> listArchive(String queueName, int limit);

    long queueDepth(String queueName);

    long archiveDepth(String queueName);
}
