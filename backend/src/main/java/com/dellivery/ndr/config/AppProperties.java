package com.dellivery.ndr.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.math.BigDecimal;

@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private RedisProps redis = new RedisProps();
    private TmsProps tms = new TmsProps();
    private QueueProps queue = new QueueProps();
    private NdrProps ndr = new NdrProps();
    private AdminProps admin = new AdminProps();
    private AiProps ai = new AiProps();
    private PricingProps pricing = new PricingProps();

    @Getter
    @Setter
    public static class RedisProps {
        private boolean enabled = true;
        private int conversationTtlMinutes = 30;
        private int dedupLockTtlSeconds = 60;
        private int rateLimitTtlSeconds = 60;
    }

    @Getter
    @Setter
    public static class TmsProps {
        private String baseUrl = "https://d2fx6o52qv8n2b.cloudfront.net";
        private String apiKey = "";
        private String webhookPublicUrl = "";
        private String webhookSecret = "";
        private int rateLimitPerMinute = 30;
        private int max5xxRetries = 3;
        private long retryInitialBackoffMs = 100;
        private long paymentUrlWaitTimeoutMs = 10000;
        private long paymentUrlPollIntervalMs = 500;
        private PollingProps polling = new PollingProps();
    }

    @Getter
    @Setter
    public static class PollingProps {
        private boolean enabled = false;
        private long intervalMs = 60000;
    }

    @Getter
    @Setter
    public static class QueueProps {
        private int workerThreads = 2;
        private boolean workersEnabled = true;
        private long pollIntervalMs = 500;
        private int maxRetries = 5;
        private int visibilityTimeoutSeconds = 10;
        private String name = "ndr_events";
        private String dlqName = "ndr_events_dlq";
    }

    @Getter
    @Setter
    public static class NdrProps {
        private int maxAttempts = 5;
        private String corsAllowedOrigins = "http://localhost:3000,https://*.vercel.app";
        private SlaProps sla = new SlaProps();
    }

    @Getter
    @Setter
    public static class SlaProps {
        private int reminderDelayMinutes = 240;
        private int escalationDelayMinutes = 720;
        private boolean schedulerEnabled = true;
        private long scanIntervalMs = 30000;
    }

    @Getter
    @Setter
    public static class AdminProps {
        private String tokenSecret = "";
        private int tokenTtlHours = 24;
    }

    @Getter
    @Setter
    public static class AiProps {
        private String apiKey = "";
        private String baseUrl = "https://generativelanguage.googleapis.com";
        private String decisionModel = "gemini-decision-2";
        private String generativeModel = "gemini-3.5-flash-lite";
        private double decisionConfidenceThreshold = 0.85;
        private double optOutUncertainThreshold = 0.45;
        private double escalationConfidenceThreshold = 0.70;
        private double generativeReplyThreshold = 0.50;
        private double replyRequiredThreshold = 0.50;
    }

    @Getter
    @Setter
    public static class PricingProps {
        private DecisionRate decision = new DecisionRate();
        private GenerativeRate generative = new GenerativeRate();
        private BigDecimal usdToInr = new BigDecimal("85.00");
    }

    @Getter
    @Setter
    public static class DecisionRate {
        private BigDecimal inputPer1m = new BigDecimal("0.10");
    }

    @Getter
    @Setter
    public static class GenerativeRate {
        private BigDecimal inputPer1m = new BigDecimal("0.30");
        private BigDecimal cachedInputPer1m = new BigDecimal("0.03");
        private BigDecimal outputPer1m = new BigDecimal("2.50");
    }
}
