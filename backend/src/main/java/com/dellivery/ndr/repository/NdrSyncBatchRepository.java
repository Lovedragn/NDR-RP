package com.dellivery.ndr.repository;

import com.dellivery.ndr.entity.NdrSyncBatch;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface NdrSyncBatchRepository extends JpaRepository<NdrSyncBatch, Long> {

    Optional<NdrSyncBatch> findTopByOrderBySyncedAtDescIdDesc();

    Optional<NdrSyncBatch> findTopBySourceOrderBySyncedAtDescIdDesc(String source);

    @Query("SELECT COALESCE(SUM(b.duplicates), 0) FROM NdrSyncBatch b")
    long sumDuplicates();
}
