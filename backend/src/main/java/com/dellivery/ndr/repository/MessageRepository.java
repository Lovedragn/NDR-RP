package com.dellivery.ndr.repository;

import com.dellivery.ndr.domain.entity.Message;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MessageRepository extends JpaRepository<Message, Long> {
    List<Message> findByConversationIdOrderByCreatedAtAsc(Long conversationId);
    List<Message> findTop12ByConversationIdOrderByCreatedAtDesc(Long conversationId);
}
