package com.dellivery.ndr.repository;

import com.dellivery.ndr.domain.entity.NdrEventLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface NdrEventLogRepository extends JpaRepository<NdrEventLog, String> {

    List<NdrEventLog> findTop20ByStatusOrderByUpdatedAtDesc(String status);
}
