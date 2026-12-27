package com.dellivery.ndr.api;

import com.dellivery.ndr.cache.RedisScratchpadService;
import com.dellivery.ndr.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/v1/health")
public class HealthController {

    private static final Logger log = LoggerFactory.getLogger(HealthController.class);

    private final RedisScratchpadService redis;
    private final AppProperties props;
    private final DataSource dataSource;

    public HealthController(RedisScratchpadService redis, AppProperties props, DataSource dataSource) {
        this.redis = redis;
        this.props = props;
        this.dataSource = dataSource;
    }

    @GetMapping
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

        boolean redisEnabled = props.getRedis().isEnabled();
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
        body.put("tmsPollingEnabled", props.getTms().getPolling().isEnabled());
        body.put("maxAttempts", props.getNdr().getMaxAttempts());
        body.put("decisionModel", props.getAi().getDecisionModel());
        body.put("generativeModel", props.getAi().getGenerativeModel());
        body.put("aiLiveConfigured", props.getAi().getApiKey() != null && !props.getAi().getApiKey().isBlank());
        body.put("usdToInr", props.getPricing().getUsdToInr());
        log.info("[HEALTH] GET /v1/health status={} db={} redis={} aiLive={}",
                dbUp ? "UP" : "DOWN", dbUp ? "UP" : "DOWN", redisStatus,
                props.getAi().getApiKey() != null && !props.getAi().getApiKey().isBlank());
        return body;
    }
}
