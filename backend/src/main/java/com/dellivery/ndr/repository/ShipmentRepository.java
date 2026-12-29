package com.dellivery.ndr.repository;

import com.dellivery.ndr.domain.entity.Shipment;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface ShipmentRepository extends JpaRepository<Shipment, Long>, JpaSpecificationExecutor<Shipment> {
    Optional<Shipment> findByAwb(String awb);
    List<Shipment> findAllByOrderByUpdatedAtDesc();

    @Query("SELECT DISTINCT s.brandName FROM Shipment s WHERE s.brandName IS NOT NULL AND s.brandName <> '' ORDER BY s.brandName ASC")
    List<String> findDistinctBrandNames();

    @Query("SELECT DISTINCT s.reasonCode FROM Shipment s WHERE s.reasonCode IS NOT NULL AND s.reasonCode <> '' ORDER BY s.reasonCode ASC")
    List<String> findDistinctReasonCodes();

    @Query("SELECT DISTINCT s.status FROM Shipment s WHERE s.status IS NOT NULL AND s.status <> '' ORDER BY s.status ASC")
    List<String> findDistinctStatuses();

    @Query("SELECT DISTINCT s.preferredLanguage FROM Shipment s WHERE s.preferredLanguage IS NOT NULL AND s.preferredLanguage <> '' ORDER BY s.preferredLanguage ASC")
    List<String> findDistinctPreferredLanguages();

    @Query("""
            SELECT s FROM Shipment s
            WHERE s.status = :status
              AND EXISTS (
                SELECT 1 FROM Message m, MessageTemplate t
                WHERE m.awb = s.awb
                  AND m.direction = 'OUTBOUND'
                  AND m.senderType = 'BOT'
                  AND m.templateId = t.id
                  AND t.templateKey IN (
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
    List<Shipment> findRecentWithStarterMessageByStatus(String status, Pageable pageable);
}
