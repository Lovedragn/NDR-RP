package com.dellivery.ndr.repository;

import com.dellivery.ndr.domain.entity.ShipmentEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ShipmentEventRepository extends JpaRepository<ShipmentEvent, Long> {
    List<ShipmentEvent> findByShipmentIdOrderByCreatedAtAsc(Long shipmentId);
    List<ShipmentEvent> findByConversationIdOrderByCreatedAtAsc(Long conversationId);
}
