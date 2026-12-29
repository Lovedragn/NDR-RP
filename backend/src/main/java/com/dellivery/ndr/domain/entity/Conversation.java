package com.dellivery.ndr.domain.entity;

import com.dellivery.ndr.domain.ConversationStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "conversations")
public class Conversation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "shipment_id", nullable = false)
    private Long shipmentId;

    @Column(name = "awb", nullable = false, length = 64)
    private String awb;

    @Column(name = "attempt_no", nullable = false)
    private int attemptNo = 1;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 40)
    private ConversationStatus status = ConversationStatus.CREATED;

    @Column(name = "language", nullable = false, length = 16)
    private String language = "en";

    @Column(name = "human_takeover", nullable = false)
    private boolean humanTakeover = false;

    @Column(name = "sla_reminder_sent_at")
    private Instant slaReminderSentAt;

    @Column(name = "last_customer_message_at")
    private Instant lastCustomerMessageAt;

    @Column(name = "last_outbound_at")
    private Instant lastOutboundAt;

    @Column(name = "pending_action", length = 40)
    private String pendingAction;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "pending_action_payload", columnDefinition = "jsonb")
    private String pendingActionPayload;

    @Column(name = "last_ai_classification", length = 64)
    private String lastAiClassification;

    @Column(name = "last_ai_confidence", precision = 5, scale = 4)
    private BigDecimal lastAiConfidence;

    @Column(name = "escalation_reason", length = 128)
    private String escalationReason;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public Conversation() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getShipmentId() { return shipmentId; }
    public void setShipmentId(Long shipmentId) { this.shipmentId = shipmentId; }
    public String getAwb() { return awb; }
    public void setAwb(String awb) { this.awb = awb; }
    public int getAttemptNo() { return attemptNo; }
    public void setAttemptNo(int attemptNo) { this.attemptNo = attemptNo; }
    public ConversationStatus getStatus() { return status; }
    public void setStatus(ConversationStatus status) { this.status = status; }
    public String getLanguage() { return language; }
    public void setLanguage(String language) { this.language = language; }
    public boolean isHumanTakeover() { return humanTakeover; }
    public void setHumanTakeover(boolean humanTakeover) { this.humanTakeover = humanTakeover; }
    public boolean isSlaReminderSent() { return slaReminderSentAt != null; }
    public void setSlaReminderSent(boolean slaReminderSent) {
        if (slaReminderSent && this.slaReminderSentAt == null) {
            this.slaReminderSentAt = Instant.now();
        } else if (!slaReminderSent) {
            this.slaReminderSentAt = null;
        }
    }
    public Instant getSlaReminderSentAt() { return slaReminderSentAt; }
    public void setSlaReminderSentAt(Instant slaReminderSentAt) { this.slaReminderSentAt = slaReminderSentAt; }
    public Instant getLastCustomerMessageAt() { return lastCustomerMessageAt; }
    public void setLastCustomerMessageAt(Instant lastCustomerMessageAt) { this.lastCustomerMessageAt = lastCustomerMessageAt; }
    public Instant getLastOutboundAt() { return lastOutboundAt; }
    public void setLastOutboundAt(Instant lastOutboundAt) { this.lastOutboundAt = lastOutboundAt; }
    public String getPendingAction() { return pendingAction; }
    public void setPendingAction(String pendingAction) { this.pendingAction = pendingAction; }
    public String getPendingActionPayload() { return pendingActionPayload; }
    public void setPendingActionPayload(String pendingActionPayload) { this.pendingActionPayload = pendingActionPayload; }
    public String getLastAiClassification() { return lastAiClassification; }
    public void setLastAiClassification(String lastAiClassification) { this.lastAiClassification = lastAiClassification; }
    public BigDecimal getLastAiConfidence() { return lastAiConfidence; }
    public void setLastAiConfidence(BigDecimal lastAiConfidence) { this.lastAiConfidence = lastAiConfidence; }
    public String getEscalationReason() { return escalationReason; }
    public void setEscalationReason(String escalationReason) { this.escalationReason = escalationReason; }
    public Instant getResolvedAt() { return resolvedAt; }
    public void setResolvedAt(Instant resolvedAt) { this.resolvedAt = resolvedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
