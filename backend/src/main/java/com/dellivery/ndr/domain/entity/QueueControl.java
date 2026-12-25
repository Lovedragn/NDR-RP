package com.dellivery.ndr.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "queue_control")
public class QueueControl {

    @Id
    @Column(name = "id")
    private Integer id = 1;

    @Column(name = "auto_dispatch_paused", nullable = false)
    private boolean autoDispatchPaused = false;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public QueueControl() {}

    public QueueControl(Integer id, boolean autoDispatchPaused) {
        this.id = id;
        this.autoDispatchPaused = autoDispatchPaused;
        this.updatedAt = Instant.now();
    }

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }
    public boolean isAutoDispatchPaused() { return autoDispatchPaused; }
    public void setAutoDispatchPaused(boolean autoDispatchPaused) { this.autoDispatchPaused = autoDispatchPaused; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
