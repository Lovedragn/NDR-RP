package com.dellivery.ndr.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "messages")
@Getter
@Setter
@NoArgsConstructor
public class Message {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "conversation_id", nullable = false)
    private Long conversationId;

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

    @Column(name = "template_id")
    private Short templateId;

    @Column(name = "model_name", length = 64)
    private String modelName;

    @Column(name = "ai_confidence", precision = 5, scale = 4)
    private BigDecimal aiConfidence;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
