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

import java.time.Instant;

@Entity
@Table(name = "rescue_outcomes")
@Getter
@Setter
@NoArgsConstructor
public class RescueOutcome {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "shipment_id", nullable = false)
    private Long shipmentId;

    @Column(name = "conversation_id", nullable = false)
    private Long conversationId;

    @Column(name = "brand_name", nullable = false, length = 128)
    private String brandName;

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

    @CreationTimestamp
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
