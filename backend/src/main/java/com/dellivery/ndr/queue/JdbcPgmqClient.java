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
import java.util.List;
import java.util.regex.Pattern;

/**
 * Real PostgreSQL {@code pgmq} implementation of {@link PgmqClient}.
 */
@Component
@Profile("!test")
@RequiredArgsConstructor
public class JdbcPgmqClient implements PgmqClient {

    private static final Pattern SAFE_QUEUE_NAME = Pattern.compile("^[a-zA-Z0-9_]+$");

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
        validateQueueName(queueName);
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
        validateQueueName(queueName);
        if (messagesJson == null || messagesJson.isEmpty()) {
            return List.of();
        }
        return jdbcTemplate.execute((Connection conn) -> {
            Array jsonbArray = conn.createArrayOf("jsonb", messagesJson.toArray(new String[0]));
            try (var ps = conn.prepareStatement("SELECT pgmq.send_batch(?, ?::jsonb[])")) {
                ps.setString(1, queueName);
                ps.setArray(2, jsonbArray);
                try (var rs = ps.executeQuery()) {
                    List<Long> ids = new java.util.ArrayList<>(messagesJson.size());
                    while (rs.next()) {
                        ids.add(rs.getLong(1));
                    }
                    return ids;
                }
            } finally {
                jsonbArray.free();
            }
        });
    }

    @Override
    public List<PgmqMessage> read(String queueName, int visibilityTimeoutSeconds, int quantity) {
        validateQueueName(queueName);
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
        validateQueueName(queueName);
        Boolean archived = jdbcTemplate.queryForObject(
                "SELECT pgmq.archive(?, ?)",
                Boolean.class,
                queueName,
                msgId
        );
        return Boolean.TRUE.equals(archived);
    }

    @Override
    public boolean delete(String queueName, long msgId) {
        validateQueueName(queueName);
        Boolean deleted = jdbcTemplate.queryForObject(
                "SELECT pgmq.delete(?, ?)",
                Boolean.class,
                queueName,
                msgId
        );
        return Boolean.TRUE.equals(deleted);
    }

    @Override
    @Transactional
    public long moveToDlq(String sourceQueue, String dlqQueue, long msgId, String dlqMessageJson) {
        validateQueueName(sourceQueue);
        validateQueueName(dlqQueue);
        long dlqMsgId = send(dlqQueue, dlqMessageJson);
        archive(sourceQueue, msgId);
        return dlqMsgId;
    }

    @Override
    public List<PgmqMessage> peekQueue(String queueName, int limit) {
        String table = qualifiedTable(queueName, "q_");
        return jdbcTemplate.query(
                "SELECT msg_id, read_ct, enqueued_at, vt, message::text AS message FROM " + table
                        + " ORDER BY msg_id ASC LIMIT ?",
                MESSAGE_MAPPER,
                Math.max(1, limit)
        );
    }

    @Override
    public List<PgmqMessage> listArchive(String queueName, int limit) {
        String table = qualifiedTable(queueName, "a_");
        return jdbcTemplate.query(
                "SELECT msg_id, read_ct, enqueued_at, vt, message::text AS message FROM " + table
                        + " ORDER BY msg_id DESC LIMIT ?",
                MESSAGE_MAPPER,
                Math.max(1, limit)
        );
    }

    @Override
    public long queueDepth(String queueName) {
        String table = qualifiedTable(queueName, "q_");
        Long count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table, Long.class);
        return count != null ? count : 0L;
    }

    @Override
    public long archiveDepth(String queueName) {
        String table = qualifiedTable(queueName, "a_");
        Long count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table, Long.class);
        return count != null ? count : 0L;
    }

    private static String qualifiedTable(String queueName, String prefix) {
        validateQueueName(queueName);
        return "pgmq." + prefix + queueName;
    }

    private static void validateQueueName(String queueName) {
        if (queueName == null || !SAFE_QUEUE_NAME.matcher(queueName).matches()) {
            throw new IllegalArgumentException("Invalid pgmq queue name: " + queueName);
        }
    }
}
