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
@Table(name = "messages")
public class Message {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "conversation_id", nullable = false)
    private Long conversationId;

    @Column(name = "awb", nullable = false, length = 64)
    private String awb;

    @Column(name = "direction", nullable = false, length = 16)
    private String direction;

    @Column(name = "sender_type", nullable = false, length = 24)
    private String senderType;

    @Column(name = "content_type", nullable = false, length = 24)
    private String contentType = "TEXT";

    @Column(name = "body_masked", nullable = false, columnDefinition = "TEXT")
    private String bodyMasked;

    @Column(name = "language", nullable = false, length = 16)
    private String language = "en";

    @Column(name = "template_key", length = 80)
    private String templateKey;

    @Column(name = "ai_model", length = 64)
    private String aiModel;

    @Column(name = "ai_intent", length = 64)
    private String aiIntent;

    @Column(name = "ai_confidence", precision = 5, scale = 4)
    private BigDecimal aiConfidence;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public Message() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getConversationId() { return conversationId; }
    public void setConversationId(Long conversationId) { this.conversationId = conversationId; }
    public String getAwb() { return awb; }
    public void setAwb(String awb) { this.awb = awb; }
    public String getDirection() { return direction; }
    public void setDirection(String direction) { this.direction = direction; }
    public String getSenderType() { return senderType; }
    public void setSenderType(String senderType) { this.senderType = senderType; }
    public String getContentType() { return contentType; }
    public void setContentType(String contentType) { this.contentType = contentType; }
    public String getBodyMasked() { return bodyMasked; }
    public void setBodyMasked(String bodyMasked) { this.bodyMasked = bodyMasked; }
    public String getLanguage() { return language; }
    public void setLanguage(String language) { this.language = language; }
    public String getTemplateKey() { return templateKey; }
    public void setTemplateKey(String templateKey) { this.templateKey = templateKey; }
    public String getAiModel() { return aiModel; }
    public void setAiModel(String aiModel) { this.aiModel = aiModel; }
    public String getAiIntent() { return aiIntent; }
    public void setAiIntent(String aiIntent) { this.aiIntent = aiIntent; }
    public BigDecimal getAiConfidence() { return aiConfidence; }
    public void setAiConfidence(BigDecimal aiConfidence) { this.aiConfidence = aiConfidence; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
