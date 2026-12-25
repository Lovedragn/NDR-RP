package com.dellivery.ndr.repository;

import com.dellivery.ndr.domain.entity.Shipment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ShipmentRepository extends JpaRepository<Shipment, Long> {
    Optional<Shipment> findByAwb(String awb);
    List<Shipment> findAllByOrderByUpdatedAtDesc();
}
