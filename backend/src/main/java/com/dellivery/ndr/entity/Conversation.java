package com.dellivery.ndr.entity;

import com.dellivery.ndr.entity.domain.ConversationStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "conversations")
@Getter
@Setter
@NoArgsConstructor
public class Conversation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "shipment_id", nullable = false)
    private Long shipmentId;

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

    @CreationTimestamp
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public boolean isSlaReminderSent() { return slaReminderSentAt != null; }
    public void setSlaReminderSent(boolean slaReminderSent) {
        if (slaReminderSent && this.slaReminderSentAt == null) {
            this.slaReminderSentAt = Instant.now();
        } else if (!slaReminderSent) {
            this.slaReminderSentAt = null;
        }
    }
}
