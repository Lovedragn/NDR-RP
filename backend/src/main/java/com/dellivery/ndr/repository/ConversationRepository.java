package com.dellivery.ndr.repository;

import com.dellivery.ndr.entity.domain.ConversationStatus;
import com.dellivery.ndr.entity.Conversation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ConversationRepository extends JpaRepository<Conversation, Long> {
    List<Conversation> findByStatusIn(Collection<ConversationStatus> statuses);
    List<Conversation> findByShipmentIdOrderByCreatedAtDesc(Long shipmentId);
    Optional<Conversation> findFirstByShipmentIdOrderByCreatedAtDesc(Long shipmentId);
}
