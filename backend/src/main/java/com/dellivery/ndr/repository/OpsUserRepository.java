package com.dellivery.ndr.repository;

import com.dellivery.ndr.domain.entity.OpsUser;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface OpsUserRepository extends JpaRepository<OpsUser, String> {
    Optional<OpsUser> findByEmailIgnoreCaseAndActiveTrue(String email);
}
