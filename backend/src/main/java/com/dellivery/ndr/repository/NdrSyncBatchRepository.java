package com.dellivery.ndr.repository;

import com.dellivery.ndr.entity.NdrSyncBatch;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface NdrSyncBatchRepository extends JpaRepository<NdrSyncBatch, Long> {

    Optional<NdrSyncBatch> findTopByOrderBySyncedAtDescIdDesc();

    Optional<NdrSyncBatch> findTopBySourceOrderBySyncedAtDescIdDesc(String source);

    @Modifying
    @Query("UPDATE NdrSyncBatch b SET b.duplicates = b.duplicates + 1 WHERE b.id = :id")
    int incrementDuplicates(@Param("id") Long id);

    @Query("SELECT COALESCE(SUM(b.duplicates), 0) FROM NdrSyncBatch b")
    long sumDuplicates();
}
