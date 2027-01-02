package com.dellivery.ndr.ai;

import com.dellivery.ndr.config.AppProperties;
import com.dellivery.ndr.entity.AiModel;
import com.dellivery.ndr.entity.AiUsageLog;
import com.dellivery.ndr.repository.AiModelRepository;
import com.dellivery.ndr.repository.AiUsageLogRepository;
import com.dellivery.ndr.sse.AnalyticsDirtyEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Real token-based USD cost ledger (ADR 0003). Zero mock or flat per-rescue pricing.
 */
@Slf4j
@Service
public class AiCostLedgerService {

    private static final BigDecimal ONE_MILLION = new BigDecimal("1000000");

    private final AppProperties props;
    private final AiUsageLogRepository usageRepo;
    private final AiModelRepository aiModelRepo;
    private final ApplicationEventPublisher eventPublisher;
    private final Set<String> registeredModels = ConcurrentHashMap.newKeySet();

    public AiCostLedgerService(AppProperties props, AiUsageLogRepository usageRepo) {
        this(props, usageRepo, null, null);
    }

    public AiCostLedgerService(AppProperties props, AiUsageLogRepository usageRepo, AiModelRepository aiModelRepo) {
        this(props, usageRepo, aiModelRepo, null);
    }

    @Autowired
    public AiCostLedgerService(
            AppProperties props,
            AiUsageLogRepository usageRepo,
            AiModelRepository aiModelRepo,
            ApplicationEventPublisher eventPublisher
    ) {
        this.props = props;
        this.usageRepo = usageRepo;
        this.aiModelRepo = aiModelRepo;
        this.eventPublisher = eventPublisher;
    }

    private String ensureModel(String modelName) {
        if (modelName == null || modelName.isBlank()) {
            return null;
        }
        String trimmed = modelName.trim();
        if (aiModelRepo != null && registeredModels.add(trimmed)) {
            if (!aiModelRepo.existsById(trimmed)) {
                aiModelRepo.save(new AiModel(trimmed));
            }
        }
        return trimmed;
    }

    public BigDecimal calculateDecisionCostUsd(int sharedInputTokens, int questionTokens) {
        int totalInput = Math.max(0, sharedInputTokens) + Math.max(0, questionTokens);
        BigDecimal rate = props.getPricing().getDecision().getInputPer1m();
        return BigDecimal.valueOf(totalInput)
                .multiply(rate)
                .divide(ONE_MILLION, 8, RoundingMode.HALF_UP);
    }

    public BigDecimal calculateGenerativeCostUsd(int promptTokens, int cachedInputTokens, int outputTokens, int thoughtTokens) {
        int safePrompt = Math.max(0, promptTokens);
        int safeCached = Math.max(0, Math.min(cachedInputTokens, safePrompt));
        int nonCached = safePrompt - safeCached;
        int billableOut = Math.max(0, outputTokens) + Math.max(0, thoughtTokens);

        BigDecimal rIn = props.getPricing().getGenerative().getInputPer1m();
        BigDecimal rCached = props.getPricing().getGenerative().getCachedInputPer1m();
        BigDecimal rOut = props.getPricing().getGenerative().getOutputPer1m();

        BigDecimal numerator = BigDecimal.valueOf(nonCached).multiply(rIn)
                .add(BigDecimal.valueOf(safeCached).multiply(rCached))
                .add(BigDecimal.valueOf(billableOut).multiply(rOut));

        return numerator.divide(ONE_MILLION, 8, RoundingMode.HALF_UP);
    }

    public BigDecimal toInr(BigDecimal usd) {
        if (usd == null) return BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);
        return usd.multiply(props.getPricing().getUsdToInr()).setScale(4, RoundingMode.HALF_UP);
    }

    public AiUsageLog recordDecisionUsage(
            Long conversationId,
            String awb,
            String purpose,
            int sharedInputTokens,
            int questionTokens,
            boolean fallbackMode,
            int latencyMs
    ) {
        String modelName = props.getAi().getDecisionModel();
        AiUsageLog usageLog = new AiUsageLog();
        usageLog.setConversationId(conversationId);
        usageLog.setAwb(awb);
        usageLog.setModelName(ensureModel(modelName));
        usageLog.setPromptTokens(Math.max(0, sharedInputTokens));
        usageLog.setQuestionTokens(Math.max(0, questionTokens));
        usageLog.setOutputTokens(0);
        usageLog.setTotalTokens(Math.max(0, sharedInputTokens) + Math.max(0, questionTokens));
        usageLog.setFallbackMode(fallbackMode);
        usageLog.setCostUsd(fallbackMode ? BigDecimal.ZERO.setScale(8, RoundingMode.HALF_UP)
                : calculateDecisionCostUsd(sharedInputTokens, questionTokens));
        usageLog.setLatencyMs(Math.max(0, latencyMs));
        AiUsageLog saved = usageRepo.save(usageLog);
        notifyAnalyticsDirty();
        log.info("[AI_COST] SYSTEM_ONE recorded awb={} convId={} purpose={} model={} inTok={} qTok={} costUsd={} fallback={} latencyMs={}",
                awb, conversationId, purpose, modelName,
                saved.getPromptTokens(), saved.getQuestionTokens(), saved.getCostUsd(), fallbackMode, saved.getLatencyMs());
        return saved;
    }

    public AiUsageLog recordGenerativeUsage(
            Long conversationId,
            String awb,
            String purpose,
            int promptTokens,
            int cachedInputTokens,
            int outputTokens,
            int thoughtTokens,
            boolean fallbackMode,
            int latencyMs
    ) {
        String modelName = props.getAi().getGenerativeModel();
        AiUsageLog usageLog = new AiUsageLog();
        usageLog.setConversationId(conversationId);
        usageLog.setAwb(awb);
        usageLog.setModelName(ensureModel(modelName));
        usageLog.setPromptTokens(Math.max(0, promptTokens));
        usageLog.setCachedInputTokens(Math.max(0, cachedInputTokens));
        usageLog.setOutputTokens(Math.max(0, outputTokens));
        usageLog.setTotalTokens(Math.max(0, promptTokens) + Math.max(0, outputTokens) + Math.max(0, thoughtTokens));
        usageLog.setFallbackMode(fallbackMode);
        usageLog.setCostUsd(fallbackMode ? BigDecimal.ZERO.setScale(8, RoundingMode.HALF_UP)
                : calculateGenerativeCostUsd(promptTokens, cachedInputTokens, outputTokens, thoughtTokens));
        usageLog.setLatencyMs(Math.max(0, latencyMs));
        AiUsageLog saved = usageRepo.save(usageLog);
        notifyAnalyticsDirty();
        log.info("[AI_COST] SYSTEM_TWO recorded awb={} convId={} purpose={} model={} inTok={} cachedTok={} outTok={} thoughtTok={} costUsd={} fallback={} latencyMs={}",
                awb, conversationId, purpose, modelName,
                saved.getPromptTokens(), saved.getCachedInputTokens(), saved.getOutputTokens(),
                Math.max(0, thoughtTokens), saved.getCostUsd(), fallbackMode, saved.getLatencyMs());
        return saved;
    }

    private void notifyAnalyticsDirty() {
        if (eventPublisher == null) {
            return;
        }
        try {
            eventPublisher.publishEvent(new AnalyticsDirtyEvent(AnalyticsDirtyEvent.Reason.AI_USAGE_LOGGED));
        } catch (Exception ex) {
            log.warn("[ANALYTICS] Non-blocking analytics dirty notification failed: {}", ex.getMessage());
        }
    }
}
