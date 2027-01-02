package com.dellivery.ndr.controller;

import com.dellivery.ndr.cache.RedisScratchpadService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/v1/health")
@RequiredArgsConstructor
@Tag(name = "Health", description = "Service health and runtime configuration status")
public class HealthController {

    private final RedisScratchpadService redis;
    private final DataSource dataSource;
    @Value("${app.redis.enabled}")
    private final boolean redisEnabled;
    @Value("${app.tms.polling.enabled}")
    private final boolean tmsPollingEnabled;
    @Value("${app.ndr.max-attempts}")
    private final int maxAttempts;
    @Value("${app.ai.decision-model}")
    private final String decisionModel;
    @Value("${app.ai.generative-model}")
    private final String generativeModel;
    @Value("${app.ai.api-key}")
    private final String aiApiKey;
    @Value("${app.pricing.usd-to-inr}")
    private final BigDecimal usdToInr;

    @GetMapping
    @Operation(summary = "Check service health status")
    public Map<String, Object> health() {
        boolean dbUp = false;
        String dbError = null;
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT 1");
             ResultSet rs = ps.executeQuery()) {
            dbUp = rs.next();
        } catch (Exception ex) {
            dbError = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
        }

        boolean redisPing = redisEnabled && redis.ping();
        String redisStatus = !redisEnabled ? "DISABLED" : (redisPing ? "UP" : "DOWN");

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", dbUp ? "UP" : "DOWN");
        body.put("service", "dellivery-ndr-rescue");
        body.put("database", dbUp ? "UP" : "DOWN");
        if (!dbUp && dbError != null) {
            body.put("databaseError", dbError);
        }
        body.put("redis", redisStatus);
        body.put("redisEnabled", redisEnabled);
        body.put("redisPing", redisPing);
        body.put("tmsPollingEnabled", tmsPollingEnabled);
        body.put("maxAttempts", maxAttempts);
        body.put("decisionModel", decisionModel);
        body.put("generativeModel", generativeModel);
        body.put("aiLiveConfigured", aiApiKey != null && !aiApiKey.isBlank());
        body.put("usdToInr", usdToInr);
        log.info("[HEALTH] GET /v1/health status={} db={} redis={} aiLive={}",
                dbUp ? "UP" : "DOWN", dbUp ? "UP" : "DOWN", redisStatus,
                aiApiKey != null && !aiApiKey.isBlank());
        return body;
    }
}
