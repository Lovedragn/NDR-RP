package com.dellivery.ndr.cache;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Mandatory Redis Cloud scratchpad (dev + prod) with automatic in-memory/DB fallback.
 * Key convention: ndr:<entity>:<id>. Mandatory TTL on every key. Never calls KEYS.
 */
@Slf4j
@Service
public class RedisScratchpadService {

    public static final String KEY_PREFIX = "ndr:";
    public static final int CONVERSATION_HISTORY_LIMIT = 12;

    private final int conversationTtlMinutes;
    private final int dedupLockTtlSeconds;
    private final int rateLimitTtlSeconds;
    private final StringRedisTemplate redisTemplate;

    // Fallback stores used only when Redis is disabled (tests) or transiently unreachable
    private final Map<String, LocalEntry> localLocks = new ConcurrentHashMap<>();
    private final Map<String, LocalHistoryEntry> localConversations = new ConcurrentHashMap<>();
    private final AtomicInteger localRateCount = new AtomicInteger(0);
    private volatile long localRateWindowStart = System.currentTimeMillis();
    private volatile long localCooldownUntilMs = 0L;

    public RedisScratchpadService(
            ObjectProvider<StringRedisTemplate> redisProvider,
            @Value("${app.redis.enabled}") boolean redisEnabled,
            @Value("${app.redis.conversation-ttl-minutes}") int conversationTtlMinutes,
            @Value("${app.redis.dedup-lock-ttl-seconds}") int dedupLockTtlSeconds,
            @Value("${app.redis.rate-limit-ttl-seconds}") int rateLimitTtlSeconds
    ) {
        this.conversationTtlMinutes = conversationTtlMinutes;
        this.dedupLockTtlSeconds = dedupLockTtlSeconds;
        this.rateLimitTtlSeconds = rateLimitTtlSeconds;
        this.redisTemplate = redisEnabled ? redisProvider.getIfAvailable() : null;
    }

    public boolean acquireDedupLock(String awb, String eventId) {
        String key = KEY_PREFIX + "lock:" + awb + ":" + (eventId == null ? "latest" : eventId);
        Duration ttl = Duration.ofSeconds(Math.max(10, dedupLockTtlSeconds));
        if (redisTemplate != null) {
            try {
                Boolean ok = redisTemplate.opsForValue().setIfAbsent(key, "1", ttl);
                return Boolean.TRUE.equals(ok);
            } catch (Exception ex) {
                log.warn("Redis lock unavailable for key={}, falling back locally: {}", key, ex.getMessage());
            }
        }
        long now = System.currentTimeMillis();
        localLocks.entrySet().removeIf(e -> e.getValue().expiresAtMs < now);
        LocalEntry existing = localLocks.putIfAbsent(key, new LocalEntry("1", now + ttl.toMillis()));
        return existing == null;
    }

    public static String conversationKey(String awb, Long conversationId) {
        String safeAwb = awb == null ? "unknown" : awb.trim();
        String safeConvId = conversationId == null ? "latest" : String.valueOf(conversationId);
        return KEY_PREFIX + "conv:" + safeAwb + ":" + safeConvId;
    }

    public static String formatConversationTurn(String senderType, String bodyMasked) {
        if (bodyMasked == null) {
            return "";
        }
        String normalizedBody = bodyMasked.replace('\r', ' ').replace('\n', ' ').trim();
        if (normalizedBody.isEmpty()) {
            return "";
        }
        String sender = (senderType == null || senderType.isBlank()) ? "UNKNOWN" : senderType.trim();
        return sender + ": " + normalizedBody;
    }

    public void appendConversationTurn(String awb, Long conversationId, String senderType, String bodyMasked) {
        String formatted = formatConversationTurn(senderType, bodyMasked);
        if (formatted.isEmpty()) {
            return;
        }
        String key = conversationKey(awb, conversationId);
        Duration ttl = conversationTtl();
        if (redisTemplate != null) {
            try {
                redisTemplate.opsForList().rightPush(key, formatted);
                redisTemplate.opsForList().trim(key, -CONVERSATION_HISTORY_LIMIT, -1);
                redisTemplate.expire(key, ttl);
                return;
            } catch (Exception ex) {
                log.warn("Redis conversation append failed for key={}: {}", key, ex.getMessage());
            }
        }
        long now = System.currentTimeMillis();
        evictExpiredLocalConversations(now);
        localConversations.compute(key, (k, existing) -> {
            Deque<String> turns = (existing == null || existing.expiresAtMs < now)
                    ? new ArrayDeque<>()
                    : new ArrayDeque<>(existing.turns);
            turns.addLast(formatted);
            while (turns.size() > CONVERSATION_HISTORY_LIMIT) {
                turns.removeFirst();
            }
            return new LocalHistoryEntry(turns, now + ttl.toMillis());
        });
    }

    public Optional<List<String>> getRecentConversationTurns(String awb, Long conversationId) {
        String key = conversationKey(awb, conversationId);
        if (redisTemplate != null) {
            try {
                List<String> items = redisTemplate.opsForList().range(key, 0, -1);
                if (items != null && !items.isEmpty()) {
                    return Optional.of(items);
                }
                return Optional.empty();
            } catch (Exception ex) {
                log.warn("Redis conversation read failed for key={}: {}", key, ex.getMessage());
            }
        }
        long now = System.currentTimeMillis();
        LocalHistoryEntry entry = localConversations.get(key);
        if (entry == null) {
            return Optional.empty();
        }
        if (entry.expiresAtMs < now) {
            localConversations.remove(key);
            return Optional.empty();
        }
        return entry.turns.isEmpty() ? Optional.empty() : Optional.of(new ArrayList<>(entry.turns));
    }

    public void replaceConversationTurns(String awb, Long conversationId, List<String> turns) {
        String key = conversationKey(awb, conversationId);
        Duration ttl = conversationTtl();
        List<String> bounded = boundTurns(turns);
        if (redisTemplate != null) {
            try {
                redisTemplate.delete(key);
                if (!bounded.isEmpty()) {
                    redisTemplate.opsForList().rightPushAll(key, bounded);
                    redisTemplate.expire(key, ttl);
                }
                return;
            } catch (Exception ex) {
                log.warn("Redis conversation hydrate failed for key={}: {}", key, ex.getMessage());
            }
        }
        long now = System.currentTimeMillis();
        evictExpiredLocalConversations(now);
        if (bounded.isEmpty()) {
            localConversations.remove(key);
        } else {
            localConversations.put(key, new LocalHistoryEntry(new ArrayDeque<>(bounded), now + ttl.toMillis()));
        }
    }

    private Duration conversationTtl() {
        return Duration.ofMinutes(Math.max(1, conversationTtlMinutes));
    }

    private static List<String> boundTurns(List<String> turns) {
        if (turns == null || turns.isEmpty()) {
            return List.of();
        }
        List<String> cleaned = new ArrayList<>();
        for (String turn : turns) {
            if (turn != null) {
                String trimmed = turn.trim();
                if (!trimmed.isEmpty()) {
                    cleaned.add(trimmed);
                }
            }
        }
        if (cleaned.size() <= CONVERSATION_HISTORY_LIMIT) {
            return cleaned;
        }
        return new ArrayList<>(cleaned.subList(cleaned.size() - CONVERSATION_HISTORY_LIMIT, cleaned.size()));
    }

    private void evictExpiredLocalConversations(long now) {
        localConversations.entrySet().removeIf(e -> e.getValue().expiresAtMs < now);
    }

    public boolean tryConsumeTmsRateLimit(int limitPerMinute) {
        long minuteBucket = Instant.now().getEpochSecond() / 60;
        String key = KEY_PREFIX + "rl:tms:" + minuteBucket;
        Duration ttl = Duration.ofSeconds(Math.max(60, rateLimitTtlSeconds));
        if (redisTemplate != null) {
            try {
                Long count = redisTemplate.opsForValue().increment(key);
                if (count != null && count == 1L) {
                    redisTemplate.expire(key, ttl);
                }
                return count == null || count <= limitPerMinute;
            } catch (Exception ex) {
                log.warn("Redis rate limit failed, falling back locally: {}", ex.getMessage());
            }
        }
        long now = System.currentTimeMillis();
        if (now - localRateWindowStart >= 60_000L) {
            synchronized (this) {
                if (now - localRateWindowStart >= 60_000L) {
                    localRateWindowStart = now;
                    localRateCount.set(0);
                }
            }
        }
        return localRateCount.incrementAndGet() <= limitPerMinute;
    }

    public void setTmsCooldownSeconds(long seconds) {
        if (seconds <= 0) {
            return;
        }
        String key = KEY_PREFIX + "cooldown:tms";
        long untilMs = System.currentTimeMillis() + (seconds * 1000L);
        if (redisTemplate != null) {
            try {
                redisTemplate.opsForValue().set(key, String.valueOf(untilMs), Duration.ofSeconds(seconds));
                return;
            } catch (Exception ex) {
                log.warn("Redis cooldown write failed: {}", ex.getMessage());
            }
        }
        localCooldownUntilMs = Math.max(localCooldownUntilMs, untilMs);
    }

    public long getRemainingTmsCooldownMs() {
        String key = KEY_PREFIX + "cooldown:tms";
        if (redisTemplate != null) {
            try {
                String val = redisTemplate.opsForValue().get(key);
                if (val != null) {
                    return Math.max(0L, Long.parseLong(val) - System.currentTimeMillis());
                }
            } catch (Exception ex) {
                log.warn("Redis cooldown read failed: {}", ex.getMessage());
            }
        }
        return Math.max(0L, localCooldownUntilMs - System.currentTimeMillis());
    }

    public boolean ping() {
        if (redisTemplate == null) {
            return false;
        }
        try {
            var connectionFactory = redisTemplate.getConnectionFactory();
            if (connectionFactory == null) return false;
            try (var conn = connectionFactory.getConnection()) {
                return "PONG".equalsIgnoreCase(conn.ping());
            }
        } catch (Exception ex) {
            return false;
        }
    }

    public Optional<String> getCachedJson(String key) {
        if (redisTemplate == null || key == null || key.isBlank()) {
            return Optional.empty();
        }
        try {
            String val = redisTemplate.opsForValue().get(key);
            return (val == null || val.isBlank()) ? Optional.empty() : Optional.of(val);
        } catch (Exception ex) {
            log.warn("Redis cache read failed for key={}, falling back to Postgres: {}", key, ex.getMessage());
            return Optional.empty();
        }
    }

    public void putCachedJson(String key, String json, Duration ttl) {
        if (redisTemplate == null || key == null || key.isBlank() || json == null || ttl == null || ttl.isNegative() || ttl.isZero()) {
            return;
        }
        try {
            redisTemplate.opsForValue().set(key, json, ttl);
        } catch (Exception ex) {
            log.warn("Redis cache write failed for key={}: {}", key, ex.getMessage());
        }
    }

    public void evictKey(String key) {
        if (redisTemplate == null || key == null || key.isBlank()) {
            return;
        }
        try {
            redisTemplate.delete(key);
        } catch (Exception ex) {
            log.warn("Redis cache eviction failed for key={}: {}", key, ex.getMessage());
        }
    }

    public List<String> activeKeysHint() {
        return List.of(
                "ndr:lock:<awb>:<eventId>",
                "ndr:conv:<awb>:<conversationId>",
                "ndr:rl:tms:<bucket>",
                "ndr:cooldown:tms",
                "ndr:analytics:summary",
                "ndr:filters:shipments"
        );
    }

    private record LocalEntry(String value, long expiresAtMs) {}
    private record LocalHistoryEntry(Deque<String> turns, long expiresAtMs) {}
}
