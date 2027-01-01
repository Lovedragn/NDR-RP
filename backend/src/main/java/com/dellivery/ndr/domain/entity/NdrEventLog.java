package com.dellivery.ndr.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;

@Entity
@Table(
        name = "ndr_event_log",
        indexes = @Index(name = "idx_ndr_event_log_awb", columnList = "awb_number")
)
@Getter
@Setter
@NoArgsConstructor
public class NdrEventLog {

    @Id
    @Column(name = "event_key", nullable = false, length = 150)
    private String eventKey;

    @Column(name = "awb_number", nullable = false, length = 50)
    private String awbNumber;

    @Column(name = "attempt_number", nullable = false)
    private int attemptNumber;

    @Column(name = "customer_id", length = 50)
    private String customerId;

    @Column(name = "status", nullable = false, length = 20)
    private String status = "PROCESSING";

    @CreationTimestamp
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public NdrEventLog(String eventKey, String awbNumber, int attemptNumber, String customerId, String status) {
        this.eventKey = eventKey;
        this.awbNumber = awbNumber;
        this.attemptNumber = attemptNumber;
        this.customerId = customerId;
        this.status = status;
    }
}
