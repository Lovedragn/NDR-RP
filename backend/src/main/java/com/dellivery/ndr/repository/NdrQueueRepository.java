package com.dellivery.ndr.repository;

import com.dellivery.ndr.domain.entity.NdrQueueEntry;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface NdrQueueRepository extends JpaRepository<NdrQueueEntry, Long> {
    Optional<NdrQueueEntry> findByDedupKey(String dedupKey);
    List<NdrQueueEntry> findTop100ByStatusInOrderByCreatedAtAscIdAsc(Collection<String> statuses);
    List<NdrQueueEntry> findTop20ByStatusOrderByUpdatedAtDesc(String status);
    List<NdrQueueEntry> findTop100ByStatusOrderByProcessedAtDescIdDesc(String status);
    long countByStatus(String status);
}
