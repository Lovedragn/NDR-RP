package com.dellivery.ndr.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(
        name = "ndr_sync_batches",
        indexes = @Index(name = "idx_ndr_sync_batches_synced_at", columnList = "synced_at DESC")
)
@Getter
@Setter
@NoArgsConstructor
public class NdrSyncBatch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "source", nullable = false, length = 32)
    private String source;

    @Column(name = "fetched", nullable = false)
    private int fetched;

    @Column(name = "enqueued", nullable = false)
    private int enqueued;

    @Column(name = "duplicates", nullable = false)
    private int duplicates;

    @Column(name = "synced_at", nullable = false)
    private Instant syncedAt = Instant.now();

    public NdrSyncBatch(String source, int fetched, int enqueued, int duplicates, Instant syncedAt) {
        this.source = source;
        this.fetched = fetched;
        this.enqueued = enqueued;
        this.duplicates = duplicates;
        this.syncedAt = syncedAt == null ? Instant.now() : syncedAt;
    }
}
