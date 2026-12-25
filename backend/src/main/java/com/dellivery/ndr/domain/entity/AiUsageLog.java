package com.dellivery.ndr.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "ai_usage_logs")
public class AiUsageLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "conversation_id")
    private Long conversationId;

    @Column(name = "awb", length = 64)
    private String awb;

    @Column(name = "model_name", nullable = false, length = 64)
    private String modelName;

    @Column(name = "model_tier", nullable = false, length = 24)
    private String modelTier;

    @Column(name = "purpose", nullable = false, length = 64)
    private String purpose;

    @Column(name = "prompt_tokens", nullable = false)
    private int promptTokens = 0;

    @Column(name = "cached_input_tokens", nullable = false)
    private int cachedInputTokens = 0;

    @Column(name = "question_tokens", nullable = false)
    private int questionTokens = 0;

    @Column(name = "output_tokens", nullable = false)
    private int outputTokens = 0;

    @Column(name = "thought_tokens", nullable = false)
    private int thoughtTokens = 0;

    @Column(name = "total_tokens", nullable = false)
    private int totalTokens = 0;

    @Column(name = "cost_usd", nullable = false, precision = 12, scale = 8)
    private BigDecimal costUsd = BigDecimal.ZERO;

    @Column(name = "fallback_mode", nullable = false)
    private boolean fallbackMode = false;

    @Column(name = "latency_ms", nullable = false)
    private int latencyMs = 0;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public AiUsageLog() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getConversationId() { return conversationId; }
    public void setConversationId(Long conversationId) { this.conversationId = conversationId; }
    public String getAwb() { return awb; }
    public void setAwb(String awb) { this.awb = awb; }
    public String getModelName() { return modelName; }
    public void setModelName(String modelName) { this.modelName = modelName; }
    public String getModelTier() { return modelTier; }
    public void setModelTier(String modelTier) { this.modelTier = modelTier; }
    public String getPurpose() { return purpose; }
    public void setPurpose(String purpose) { this.purpose = purpose; }
    public int getPromptTokens() { return promptTokens; }
    public void setPromptTokens(int promptTokens) { this.promptTokens = promptTokens; }
    public int getCachedInputTokens() { return cachedInputTokens; }
    public void setCachedInputTokens(int cachedInputTokens) { this.cachedInputTokens = cachedInputTokens; }
    public int getQuestionTokens() { return questionTokens; }
    public void setQuestionTokens(int questionTokens) { this.questionTokens = questionTokens; }
    public int getOutputTokens() { return outputTokens; }
    public void setOutputTokens(int outputTokens) { this.outputTokens = outputTokens; }
    public int getThoughtTokens() { return thoughtTokens; }
    public void setThoughtTokens(int thoughtTokens) { this.thoughtTokens = thoughtTokens; }
    public int getTotalTokens() { return totalTokens; }
    public void setTotalTokens(int totalTokens) { this.totalTokens = totalTokens; }
    public BigDecimal getCostUsd() { return costUsd; }
    public void setCostUsd(BigDecimal costUsd) { this.costUsd = costUsd; }
    public boolean isFallbackMode() { return fallbackMode; }
    public void setFallbackMode(boolean fallbackMode) { this.fallbackMode = fallbackMode; }
    public int getLatencyMs() { return latencyMs; }
    public void setLatencyMs(int latencyMs) { this.latencyMs = latencyMs; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
