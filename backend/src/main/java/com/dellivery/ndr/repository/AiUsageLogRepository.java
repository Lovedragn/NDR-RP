package com.dellivery.ndr.repository;

import com.dellivery.ndr.domain.entity.AiUsageLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AiUsageLogRepository extends JpaRepository<AiUsageLog, Long> {
    List<AiUsageLog> findByConversationIdOrderByCreatedAtAsc(Long conversationId);
    List<AiUsageLog> findByAwbOrderByCreatedAtAsc(String awb);
}
