package com.dellivery.ndr.repository;

import com.dellivery.ndr.domain.entity.AiModel;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AiModelRepository extends JpaRepository<AiModel, Short> {
    Optional<AiModel> findByModelName(String modelName);
}
