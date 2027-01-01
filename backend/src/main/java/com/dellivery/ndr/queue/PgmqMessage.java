package com.dellivery.ndr.queue;

import java.time.Instant;

/**
 * Immutable snapshot of a message stored in a {@code pgmq} queue or archive table.
 */
public record PgmqMessage(
        long msgId,
        int readCt,
        Instant enqueuedAt,
        Instant vt,
        String message
) {
}
