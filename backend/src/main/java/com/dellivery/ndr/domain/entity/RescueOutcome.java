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
@Table(name = "rescue_outcomes")
public class RescueOutcome {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "shipment_id", nullable = false)
    private Long shipmentId;

    @Column(name = "conversation_id", nullable = false)
    private Long conversationId;

    @Column(name = "awb", nullable = false, length = 64)
    private String awb;

    @Column(name = "brand_code", nullable = false, length = 64)
    private String brandCode;

    @Column(name = "reason_code", nullable = false, length = 64)
    private String reasonCode;

    @Column(name = "language", nullable = false, length = 16)
    private String language;

    @Column(name = "outcome", nullable = false, length = 48)
    private String outcome;

    @Column(name = "action_taken", length = 48)
    private String actionTaken;

    @Column(name = "idempotency_key", length = 160)
    private String idempotencyKey;

    @Column(name = "resolution_seconds")
    private Long resolutionSeconds;

    @Column(name = "total_ai_cost_usd", nullable = false, precision = 12, scale = 8)
    private BigDecimal totalAiCostUsd = BigDecimal.ZERO;

    @Column(name = "total_ai_calls", nullable = false)
    private int totalAiCalls = 0;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public RescueOutcome() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getShipmentId() { return shipmentId; }
    public void setShipmentId(Long shipmentId) { this.shipmentId = shipmentId; }
    public Long getConversationId() { return conversationId; }
    public void setConversationId(Long conversationId) { this.conversationId = conversationId; }
    public String getAwb() { return awb; }
    public void setAwb(String awb) { this.awb = awb; }
    public String getBrandCode() { return brandCode; }
    public void setBrandCode(String brandCode) { this.brandCode = brandCode; }
    public String getReasonCode() { return reasonCode; }
    public void setReasonCode(String reasonCode) { this.reasonCode = reasonCode; }
    public String getLanguage() { return language; }
    public void setLanguage(String language) { this.language = language; }
    public String getOutcome() { return outcome; }
    public void setOutcome(String outcome) { this.outcome = outcome; }
    public String getActionTaken() { return actionTaken; }
    public void setActionTaken(String actionTaken) { this.actionTaken = actionTaken; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
    public Long getResolutionSeconds() { return resolutionSeconds; }
    public void setResolutionSeconds(Long resolutionSeconds) { this.resolutionSeconds = resolutionSeconds; }
    public BigDecimal getTotalAiCostUsd() { return totalAiCostUsd; }
    public void setTotalAiCostUsd(BigDecimal totalAiCostUsd) { this.totalAiCostUsd = totalAiCostUsd; }
    public int getTotalAiCalls() { return totalAiCalls; }
    public void setTotalAiCalls(int totalAiCalls) { this.totalAiCalls = totalAiCalls; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
