package com.dellivery.ndr.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;

@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private RedisProps redis = new RedisProps();
    private TmsProps tms = new TmsProps();
    private QueueProps queue = new QueueProps();
    private NdrProps ndr = new NdrProps();
    private AdminProps admin = new AdminProps();
    private AiProps ai = new AiProps();
    private PricingProps pricing = new PricingProps();

    public RedisProps getRedis() { return redis; }
    public void setRedis(RedisProps redis) { this.redis = redis; }
    public TmsProps getTms() { return tms; }
    public void setTms(TmsProps tms) { this.tms = tms; }
    public QueueProps getQueue() { return queue; }
    public void setQueue(QueueProps queue) { this.queue = queue; }
    public NdrProps getNdr() { return ndr; }
    public void setNdr(NdrProps ndr) { this.ndr = ndr; }
    public AdminProps getAdmin() { return admin; }
    public void setAdmin(AdminProps admin) { this.admin = admin; }
    public AiProps getAi() { return ai; }
    public void setAi(AiProps ai) { this.ai = ai; }
    public PricingProps getPricing() { return pricing; }
    public void setPricing(PricingProps pricing) { this.pricing = pricing; }

    public static class RedisProps {
        private boolean enabled = true;
        private int conversationTtlMinutes = 30;
        private int dedupLockTtlSeconds = 60;
        private int rateLimitTtlSeconds = 60;

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public int getConversationTtlMinutes() { return conversationTtlMinutes; }
        public void setConversationTtlMinutes(int v) { this.conversationTtlMinutes = v; }
        public int getDedupLockTtlSeconds() { return dedupLockTtlSeconds; }
        public void setDedupLockTtlSeconds(int v) { this.dedupLockTtlSeconds = v; }
        public int getRateLimitTtlSeconds() { return rateLimitTtlSeconds; }
        public void setRateLimitTtlSeconds(int v) { this.rateLimitTtlSeconds = v; }
    }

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

        public String getBaseUrl() { return baseUrl; }
        public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
        public String getApiKey() { return apiKey; }
        public void setApiKey(String apiKey) { this.apiKey = apiKey; }
        public String getWebhookPublicUrl() { return webhookPublicUrl; }
        public void setWebhookPublicUrl(String webhookPublicUrl) { this.webhookPublicUrl = webhookPublicUrl; }
        public String getWebhookSecret() { return webhookSecret; }
        public void setWebhookSecret(String webhookSecret) { this.webhookSecret = webhookSecret; }
        public int getRateLimitPerMinute() { return rateLimitPerMinute; }
        public void setRateLimitPerMinute(int v) { this.rateLimitPerMinute = v; }
        public int getMax5xxRetries() { return max5xxRetries; }
        public void setMax5xxRetries(int v) { this.max5xxRetries = v; }
        public long getRetryInitialBackoffMs() { return retryInitialBackoffMs; }
        public void setRetryInitialBackoffMs(long v) { this.retryInitialBackoffMs = v; }
        public long getPaymentUrlWaitTimeoutMs() { return paymentUrlWaitTimeoutMs; }
        public void setPaymentUrlWaitTimeoutMs(long v) { this.paymentUrlWaitTimeoutMs = v; }
        public long getPaymentUrlPollIntervalMs() { return paymentUrlPollIntervalMs; }
        public void setPaymentUrlPollIntervalMs(long v) { this.paymentUrlPollIntervalMs = v; }
        public PollingProps getPolling() { return polling; }
        public void setPolling(PollingProps polling) { this.polling = polling; }
    }

    public static class PollingProps {
        private boolean enabled = false;
        private long intervalMs = 60000;

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public long getIntervalMs() { return intervalMs; }
        public void setIntervalMs(long intervalMs) { this.intervalMs = intervalMs; }
    }

    public static class QueueProps {
        private int workerThreads = 2;
        private boolean workersEnabled = true;
        private long pollIntervalMs = 500;
        private int maxRetries = 3;

        public int getWorkerThreads() { return workerThreads; }
        public void setWorkerThreads(int workerThreads) { this.workerThreads = workerThreads; }
        public boolean isWorkersEnabled() { return workersEnabled; }
        public void setWorkersEnabled(boolean workersEnabled) { this.workersEnabled = workersEnabled; }
        public long getPollIntervalMs() { return pollIntervalMs; }
        public void setPollIntervalMs(long pollIntervalMs) { this.pollIntervalMs = pollIntervalMs; }
        public int getMaxRetries() { return maxRetries; }
        public void setMaxRetries(int maxRetries) { this.maxRetries = maxRetries; }
    }

    public static class NdrProps {
        private int maxAttempts = 5;
        private String corsAllowedOrigins = "http://localhost:3000,https://*.vercel.app";
        private SlaProps sla = new SlaProps();

        public int getMaxAttempts() { return maxAttempts; }
        public void setMaxAttempts(int maxAttempts) { this.maxAttempts = maxAttempts; }
        public String getCorsAllowedOrigins() { return corsAllowedOrigins; }
        public void setCorsAllowedOrigins(String v) { this.corsAllowedOrigins = v; }
        public SlaProps getSla() { return sla; }
        public void setSla(SlaProps sla) { this.sla = sla; }
    }

    public static class SlaProps {
        private int reminderDelayMinutes = 240;
        private int escalationDelayMinutes = 720;
        private boolean schedulerEnabled = true;
        private long scanIntervalMs = 30000;

        public int getReminderDelayMinutes() { return reminderDelayMinutes; }
        public void setReminderDelayMinutes(int v) { this.reminderDelayMinutes = v; }
        public int getEscalationDelayMinutes() { return escalationDelayMinutes; }
        public void setEscalationDelayMinutes(int v) { this.escalationDelayMinutes = v; }
        public boolean isSchedulerEnabled() { return schedulerEnabled; }
        public void setSchedulerEnabled(boolean v) { this.schedulerEnabled = v; }
        public long getScanIntervalMs() { return scanIntervalMs; }
        public void setScanIntervalMs(long v) { this.scanIntervalMs = v; }
    }

    public static class AdminProps {
        private String email = "admin@dellivery.demo";
        private String password = "demo-admin-2026";
        private String tokenSecret = "dellivery-ndr-demo-secret-key-change-in-prod";
        private int tokenTtlHours = 24;

        public String getEmail() { return email; }
        public void setEmail(String email) { this.email = email; }
        public String getPassword() { return password; }
        public void setPassword(String password) { this.password = password; }
        public String getTokenSecret() { return tokenSecret; }
        public void setTokenSecret(String tokenSecret) { this.tokenSecret = tokenSecret; }
        public int getTokenTtlHours() { return tokenTtlHours; }
        public void setTokenTtlHours(int tokenTtlHours) { this.tokenTtlHours = tokenTtlHours; }
    }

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

        public String getApiKey() { return apiKey; }
        public void setApiKey(String apiKey) { this.apiKey = apiKey; }
        public String getBaseUrl() { return baseUrl; }
        public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
        public String getDecisionModel() { return decisionModel; }
        public void setDecisionModel(String decisionModel) { this.decisionModel = decisionModel; }
        public String getGenerativeModel() { return generativeModel; }
        public void setGenerativeModel(String generativeModel) { this.generativeModel = generativeModel; }
        public double getDecisionConfidenceThreshold() { return decisionConfidenceThreshold; }
        public void setDecisionConfidenceThreshold(double v) { this.decisionConfidenceThreshold = v; }
        public double getOptOutUncertainThreshold() { return optOutUncertainThreshold; }
        public void setOptOutUncertainThreshold(double v) { this.optOutUncertainThreshold = v; }
        public double getEscalationConfidenceThreshold() { return escalationConfidenceThreshold; }
        public void setEscalationConfidenceThreshold(double v) { this.escalationConfidenceThreshold = v; }
        public double getGenerativeReplyThreshold() { return generativeReplyThreshold; }
        public void setGenerativeReplyThreshold(double v) { this.generativeReplyThreshold = v; }
        public double getReplyRequiredThreshold() { return replyRequiredThreshold; }
        public void setReplyRequiredThreshold(double v) { this.replyRequiredThreshold = v; }
    }

    public static class PricingProps {
        private DecisionRate decision = new DecisionRate();
        private GenerativeRate generative = new GenerativeRate();
        private BigDecimal usdToInr = new BigDecimal("85.00");

        public DecisionRate getDecision() { return decision; }
        public void setDecision(DecisionRate decision) { this.decision = decision; }
        public GenerativeRate getGenerative() { return generative; }
        public void setGenerative(GenerativeRate generative) { this.generative = generative; }
        public BigDecimal getUsdToInr() { return usdToInr; }
        public void setUsdToInr(BigDecimal usdToInr) { this.usdToInr = usdToInr; }
    }

    public static class DecisionRate {
        private BigDecimal inputPer1m = new BigDecimal("0.10");

        public BigDecimal getInputPer1m() { return inputPer1m; }
        public void setInputPer1m(BigDecimal inputPer1m) { this.inputPer1m = inputPer1m; }
    }

    public static class GenerativeRate {
        private BigDecimal inputPer1m = new BigDecimal("0.30");
        private BigDecimal cachedInputPer1m = new BigDecimal("0.03");
        private BigDecimal outputPer1m = new BigDecimal("2.50");

        public BigDecimal getInputPer1m() { return inputPer1m; }
        public void setInputPer1m(BigDecimal inputPer1m) { this.inputPer1m = inputPer1m; }
        public BigDecimal getCachedInputPer1m() { return cachedInputPer1m; }
        public void setCachedInputPer1m(BigDecimal cachedInputPer1m) { this.cachedInputPer1m = cachedInputPer1m; }
        public BigDecimal getOutputPer1m() { return outputPer1m; }
        public void setOutputPer1m(BigDecimal outputPer1m) { this.outputPer1m = outputPer1m; }
    }
}
