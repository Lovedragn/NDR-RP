package com.dellivery.ndr.api;

import com.dellivery.ndr.cache.RedisScratchpadService;
import com.dellivery.ndr.config.AppProperties;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/v1/health")
public class HealthController {

    private final RedisScratchpadService redis;
    private final AppProperties props;

    public HealthController(RedisScratchpadService redis, AppProperties props) {
        this.redis = redis;
        this.props = props;
    }

    @GetMapping
    public Map<String, Object> health() {
        return Map.of(
                "status", "UP",
                "service", "dellivery-ndr-rescue",
                "redisEnabled", props.getRedis().isEnabled(),
                "redisPing", redis.ping(),
                "tmsPollingEnabled", props.getTms().getPolling().isEnabled(),
                "maxAttempts", props.getNdr().getMaxAttempts(),
                "decisionModel", props.getAi().getDecisionModel(),
                "generativeModel", props.getAi().getGenerativeModel(),
                "aiLiveConfigured", props.getAi().getApiKey() != null && !props.getAi().getApiKey().isBlank(),
                "usdToInr", props.getPricing().getUsdToInr()
        );
    }
}
