package com.dellivery.ndr.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;

@Entity
@Table(name = "queue_control")
@Getter
@Setter
@NoArgsConstructor
public class QueueControl {

    @Id
    @Column(name = "id")
    private Integer id = 1;

    @Column(name = "auto_dispatch_paused", nullable = false)
    private boolean autoDispatchPaused = false;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public QueueControl(Integer id, boolean autoDispatchPaused) {
        this.id = id;
        this.autoDispatchPaused = autoDispatchPaused;
        this.updatedAt = Instant.now();
    }
}
