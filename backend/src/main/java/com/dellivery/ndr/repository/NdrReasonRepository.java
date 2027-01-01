package com.dellivery.ndr.repository;

import com.dellivery.ndr.entity.NdrReason;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NdrReasonRepository extends JpaRepository<NdrReason, String> {
}
