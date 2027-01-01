package com.dellivery.ndr.queue;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Array;
import java.sql.Connection;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Real PostgreSQL {@code pgmq} implementation of {@link PgmqClient}.
 */
@Component
@Profile("!test")
@RequiredArgsConstructor
public class JdbcPgmqClient implements PgmqClient {

    private static final RowMapper<PgmqMessage> MESSAGE_MAPPER = (rs, rowNum) -> {
        Timestamp enqueuedAt = rs.getTimestamp("enqueued_at");
        Timestamp vt = rs.getTimestamp("vt");
        return new PgmqMessage(
                rs.getLong("msg_id"),
                rs.getInt("read_ct"),
                enqueuedAt != null ? enqueuedAt.toInstant() : Instant.EPOCH,
                vt != null ? vt.toInstant() : Instant.EPOCH,
                rs.getString("message")
        );
    };

    private final JdbcTemplate jdbcTemplate;

    @Override
    public long send(String queueName, String messageJson) {
        PgmqClient.validateQueueName(queueName);
        Long msgId = jdbcTemplate.queryForObject(
                "SELECT pgmq.send(?, ?::jsonb)",
                Long.class,
                queueName,
                messageJson
        );
        if (msgId == null) {
            throw new IllegalStateException("pgmq.send returned null msg_id for queue " + queueName);
        }
        return msgId;
    }

    @Override
    public List<Long> sendBatch(String queueName, List<String> messagesJson) {
        PgmqClient.validateQueueName(queueName);
        if (messagesJson == null || messagesJson.isEmpty()) {
            return List.of();
        }
        return jdbcTemplate.execute((Connection conn) -> {
            Array textArray = conn.createArrayOf("text", messagesJson.toArray(new String[0]));
            try (var ps = conn.prepareStatement("SELECT pgmq.send_batch(?, ?::text[]::jsonb[])")) {
                ps.setString(1, queueName);
                ps.setArray(2, textArray);
                try (var rs = ps.executeQuery()) {
                    List<Long> ids = new ArrayList<>(messagesJson.size());
                    while (rs.next()) {
                        ids.add(rs.getLong(1));
                    }
                    return ids;
                }
            } finally {
                textArray.free();
            }
        });
    }

    @Override
    public List<PgmqMessage> read(String queueName, int visibilityTimeoutSeconds, int quantity) {
        PgmqClient.validateQueueName(queueName);
        if (quantity <= 0) {
            return List.of();
        }
        return jdbcTemplate.query(
                "SELECT msg_id, read_ct, enqueued_at, vt, message::text AS message FROM pgmq.read(?, ?, ?)",
                MESSAGE_MAPPER,
                queueName,
                visibilityTimeoutSeconds,
                quantity
        );
    }

    @Override
    public boolean archive(String queueName, long msgId) {
        return callBooleanFn("pgmq.archive", queueName, msgId);
    }

    @Override
    public boolean delete(String queueName, long msgId) {
        return callBooleanFn("pgmq.delete", queueName, msgId);
    }

    @Override
    @Transactional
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
        return queryTable(queueName, "q_", "ASC", limit);
    }

    @Override
    public List<PgmqMessage> listArchive(String queueName, int limit) {
        return queryTable(queueName, "a_", "DESC", limit);
    }

    @Override
    public long queueDepth(String queueName) {
        return countTable(queueName, "q_");
    }

    @Override
    public long archiveDepth(String queueName) {
        return countTable(queueName, "a_");
    }

    private boolean callBooleanFn(String fnName, String queueName, long msgId) {
        PgmqClient.validateQueueName(queueName);
        Boolean result = jdbcTemplate.queryForObject(
                "SELECT " + fnName + "(?, ?)",
                Boolean.class,
                queueName,
                msgId
        );
        return Boolean.TRUE.equals(result);
    }

    private List<PgmqMessage> queryTable(String queueName, String prefix, String order, int limit) {
        String table = qualifiedTable(queueName, prefix);
        return jdbcTemplate.query(
                "SELECT msg_id, read_ct, enqueued_at, vt, message::text AS message FROM " + table
                        + " ORDER BY msg_id " + order + " LIMIT ?",
                MESSAGE_MAPPER,
                Math.max(1, limit)
        );
    }

    private long countTable(String queueName, String prefix) {
        String table = qualifiedTable(queueName, prefix);
        Long count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table, Long.class);
        return count != null ? count : 0L;
    }

    private static String qualifiedTable(String queueName, String prefix) {
        PgmqClient.validateQueueName(queueName);
        return "pgmq." + prefix + queueName;
    }
}
