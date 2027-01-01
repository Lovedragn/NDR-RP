package com.dellivery.ndr.queue;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InMemoryPgmqClientTest {

    private static final String QUEUE = "ndr_events";
    private static final String DLQ = "ndr_events_dlq";

    private AtomicReference<Instant> now;
    private InMemoryPgmqClient client;

    @BeforeEach
    void setUp() {
        now = new AtomicReference<>(Instant.parse("2027-01-01T00:00:00Z"));
        Clock mutableClock = new Clock() {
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
                return now.get();
            }
        };
        client = new InMemoryPgmqClient(mutableClock);
    }

    @Test
    void readsMessagesInFifoOrderAndSupportsBatchSend() {
        long first = client.send(QUEUE, "{\"awb\":\"AWB-1\"}");
        List<Long> batchIds = client.sendBatch(QUEUE, List.of("{\"awb\":\"AWB-2\"}", "{\"awb\":\"AWB-3\"}"));

        assertThat(batchIds).hasSize(2).containsExactly(first + 1, first + 2);
        assertThat(client.queueDepth(QUEUE)).isEqualTo(3);

        List<PgmqMessage> firstTwo = client.read(QUEUE, 10, 2);
        assertThat(firstTwo).extracting(PgmqMessage::msgId).containsExactly(first, first + 1);
        assertThat(firstTwo).extracting(PgmqMessage::readCt).containsOnly(1);

        List<PgmqMessage> remaining = client.read(QUEUE, 10, 5);
        assertThat(remaining).extracting(PgmqMessage::msgId).containsExactly(first + 2);
    }

    @Test
    void redeliversAfterVisibilityTimeoutExpiryAndIncrementsReadCt() {
        long msgId = client.send(QUEUE, "{\"awb\":\"AWB-RETRY\"}");

        List<PgmqMessage> attempt1 = client.read(QUEUE, 10, 1);
        assertThat(attempt1).hasSize(1);
        assertThat(attempt1.getFirst().msgId()).isEqualTo(msgId);
        assertThat(attempt1.getFirst().readCt()).isEqualTo(1);

        // Before visibility timeout expires, message is invisible
        now.updateAndGet(t -> t.plus(Duration.ofSeconds(9)));
        assertThat(client.read(QUEUE, 10, 1)).isEmpty();

        // Once visibility timeout expires, message is redelivered with incremented read_ct
        now.updateAndGet(t -> t.plus(Duration.ofSeconds(1)));
        List<PgmqMessage> attempt2 = client.read(QUEUE, 10, 1);
        assertThat(attempt2).hasSize(1);
        assertThat(attempt2.getFirst().msgId()).isEqualTo(msgId);
        assertThat(attempt2.getFirst().readCt()).isEqualTo(2);
    }

    @Test
    void archivesMessageOutOfActiveQueueAndIntoArchive() {
        long msgId = client.send(QUEUE, "{\"awb\":\"AWB-OK\"}");

        boolean archived = client.archive(QUEUE, msgId);

        assertThat(archived).isTrue();
        assertThat(client.archive(QUEUE, msgId)).isFalse();
        assertThat(client.queueDepth(QUEUE)).isZero();
        assertThat(client.archiveDepth(QUEUE)).isEqualTo(1);
        assertThat(client.peekQueue(QUEUE, 10)).isEmpty();
        assertThat(client.listArchive(QUEUE, 10))
                .extracting(PgmqMessage::msgId)
                .containsExactly(msgId);
    }

    @Test
    void deletesMessageWithoutArchiving() {
        long msgId = client.send(QUEUE, "{\"awb\":\"AWB-DEL\"}");

        boolean deleted = client.delete(QUEUE, msgId);

        assertThat(deleted).isTrue();
        assertThat(client.delete(QUEUE, msgId)).isFalse();
        assertThat(client.queueDepth(QUEUE)).isZero();
        assertThat(client.archiveDepth(QUEUE)).isZero();
    }

    @Test
    void moveToDlqPublishesToDlqAndArchivesSourceMessage() {
        long sourceId = client.send(QUEUE, "{\"awb\":\"AWB-FAIL\"}");
        client.read(QUEUE, 10, 1);

        long dlqId = client.moveToDlq(QUEUE, DLQ, sourceId, "{\"awb\":\"AWB-FAIL\",\"error\":\"boom\"}");

        assertThat(client.queueDepth(QUEUE)).isZero();
        assertThat(client.archiveDepth(QUEUE)).isEqualTo(1);
        assertThat(client.queueDepth(DLQ)).isEqualTo(1);

        List<PgmqMessage> dlqMessages = client.peekQueue(DLQ, 10);
        assertThat(dlqMessages).hasSize(1);
        assertThat(dlqMessages.getFirst().msgId()).isEqualTo(dlqId);
        assertThat(dlqMessages.getFirst().message()).contains("\"error\":\"boom\"");
    }

    @Test
    void moveToDlqFailsWithoutPublishingWhenSourceMessageIsMissing() {
        assertThatThrownBy(() -> client.moveToDlq(QUEUE, DLQ, 999L, "{\"error\":\"missing\"}"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("999");

        assertThat(client.queueDepth(DLQ)).isZero();
    }

    @Test
    void rejectsInvalidQueueNamesConsistently() {
        assertThatThrownBy(() -> client.send("ndr-events; DROP TABLE x", "{}"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
