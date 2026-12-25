package com.dellivery.ndr.cache;

import com.dellivery.ndr.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Mandatory Redis Cloud scratchpad (dev + prod) with automatic in-memory/DB fallback.
 * Key convention: ndr:<entity>:<id>. Mandatory TTL on every key. Never calls KEYS.
 */
@Service
public class RedisScratchpadService {

    private static final Logger log = LoggerFactory.getLogger(RedisScratchpadService.class);
    public static final String KEY_PREFIX = "ndr:";

    private final AppProperties props;
    private final StringRedisTemplate redisTemplate;

    // Fallback stores used only when Redis is disabled (tests) or transiently unreachable
    private final Map<String, LocalEntry> localLocks = new ConcurrentHashMap<>();
    private final Map<String, String> localValues = new ConcurrentHashMap<>();
    private final AtomicInteger localRateCount = new AtomicInteger(0);
    private volatile long localRateWindowStart = System.currentTimeMillis();
    private volatile long localCooldownUntilMs = 0L;

    public RedisScratchpadService(AppProperties props, ObjectProvider<StringRedisTemplate> redisProvider) {
        this.props = props;
        this.redisTemplate = props.getRedis().isEnabled() ? redisProvider.getIfAvailable() : null;
    }

    public boolean acquireDedupLock(String awb, String eventId) {
        String key = KEY_PREFIX + "lock:" + awb + ":" + (eventId == null ? "latest" : eventId);
        Duration ttl = Duration.ofSeconds(Math.max(10, props.getRedis().getDedupLockTtlSeconds()));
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

    public void cacheRecentRedactedTurns(String awb, String redactedJson) {
        String key = KEY_PREFIX + "conv:" + awb;
        Duration ttl = Duration.ofMinutes(Math.max(1, props.getRedis().getConversationTtlMinutes()));
        if (redisTemplate != null) {
            try {
                redisTemplate.opsForValue().set(key, redactedJson, ttl);
                return;
            } catch (Exception ex) {
                log.warn("Redis cache write failed for key={}: {}", key, ex.getMessage());
            }
        }
        localValues.put(key, redactedJson);
    }

    public Optional<String> getRecentRedactedTurns(String awb) {
        String key = KEY_PREFIX + "conv:" + awb;
        if (redisTemplate != null) {
            try {
                return Optional.ofNullable(redisTemplate.opsForValue().get(key));
            } catch (Exception ex) {
                log.warn("Redis cache read failed for key={}: {}", key, ex.getMessage());
            }
        }
        return Optional.ofNullable(localValues.get(key));
    }

    public boolean tryConsumeTmsRateLimit(int limitPerMinute) {
        long minuteBucket = Instant.now().getEpochSecond() / 60;
        String key = KEY_PREFIX + "rl:tms:" + minuteBucket;
        Duration ttl = Duration.ofSeconds(Math.max(60, props.getRedis().getRateLimitTtlSeconds()));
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

    public List<String> activeKeysHint() {
        return List.of("ndr:lock:<awb>:<eventId>", "ndr:conv:<awb>", "ndr:rl:tms:<bucket>", "ndr:cooldown:tms");
    }

    private record LocalEntry(String value, long expiresAtMs) {}
}
