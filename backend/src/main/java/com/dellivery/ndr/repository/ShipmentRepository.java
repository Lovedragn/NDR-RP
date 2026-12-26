package com.dellivery.ndr.repository;

import com.dellivery.ndr.domain.entity.Shipment;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface ShipmentRepository extends JpaRepository<Shipment, Long> {
    Optional<Shipment> findByAwb(String awb);
    List<Shipment> findAllByOrderByUpdatedAtDesc();

    @Query("""
            SELECT s FROM Shipment s
            WHERE EXISTS (
                SELECT 1 FROM Message m
                WHERE m.awb = s.awb
                  AND m.direction = 'OUTBOUND'
                  AND m.senderType = 'BOT'
                  AND m.templateKey IN (
                      'TPL_ADDRESS_LANDMARK',
                      'TPL_ADDRESS_PINCODE',
                      'TPL_ADDRESS_INCOMPLETE',
                      'TPL_COD_PREPAID_SWITCH',
                      'TPL_COD_CASH_REATTEMPT',
                      'TPL_DOOR_LOCKED',
                      'TPL_CUSTOMER_UNAVAILABLE',
                      'TPL_FUTURE_DELIVERY',
                      'TPL_NOT_ORDERED_CHECK',
                      'TPL_REFUSAL_CONFIRM',
                      'TPL_OTHER_REASON'
                  )
            )
            ORDER BY s.updatedAt DESC
            """)
    List<Shipment> findRecentWithStarterMessage(Pageable pageable);
}
