package com.dellivery.ndr.repository;

import com.dellivery.ndr.domain.entity.RescueOutcome;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RescueOutcomeRepository extends JpaRepository<RescueOutcome, Long> {
    List<RescueOutcome> findByAwbOrderByCreatedAtDesc(String awb);
    List<RescueOutcome> findAllByOrderByCreatedAtDesc();
}
