package com.dellivery.ndr.sse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Issues short-lived, opaque, single-use SSE tickets so operators can open
 * {@code GET /v1/ops/stream?ticket=...} without putting a Bearer JWT in the URL.
 */
@Service
public class SseTicketService {

    public static final Duration DEFAULT_TTL = Duration.ofSeconds(30);
    private static final int TICKET_BYTES = 32;

    private final Clock clock;
    private final Duration ttl;
    private final SecureRandom secureRandom = new SecureRandom();
    private final ConcurrentHashMap<String, TicketEntry> tickets = new ConcurrentHashMap<>();

    @Autowired
    public SseTicketService(Clock clock) {
        this(clock, DEFAULT_TTL);
    }

    SseTicketService(Clock clock, Duration ttl) {
        this.clock = clock;
        this.ttl = ttl;
    }

    /**
     * Generates an opaque URL-safe ticket valid for {@link #DEFAULT_TTL} (30s).
     * Never embeds or derives from the caller's Bearer token.
     */
    public TicketResponse issueTicket(String principalEmail) {
        Instant now = clock.instant();
        purgeExpired(now);

        byte[] bytes = new byte[TICKET_BYTES];
        secureRandom.nextBytes(bytes);
        String ticket = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant expiresAt = now.plus(ttl);
        String principal = (principalEmail == null || principalEmail.isBlank())
                ? "ops-operator"
                : principalEmail.trim().toLowerCase();

        tickets.put(ticket, new TicketEntry(principal, expiresAt));
        return new TicketResponse(ticket, ttl.toSeconds(), expiresAt);
    }

    /**
     * Atomically consumes a ticket once. Returns empty if missing, already consumed, or expired.
     */
    public Optional<String> consumeTicket(String ticket) {
        if (ticket == null || ticket.isBlank()) {
            return Optional.empty();
        }
        String normalized = ticket.trim();
        TicketEntry entry = tickets.remove(normalized);
        if (entry == null) {
            return Optional.empty();
        }
        if (!clock.instant().isBefore(entry.expiresAt())) {
            return Optional.empty();
        }
        return Optional.of(entry.principalEmail());
    }

    private void purgeExpired(Instant now) {
        tickets.entrySet().removeIf(e -> !now.isBefore(e.getValue().expiresAt()));
    }

    private record TicketEntry(String principalEmail, Instant expiresAt) {}

    public record TicketResponse(String ticket, long expiresInSeconds, Instant expiresAt) {}
}
