package com.dellivery.ndr.repository;

import com.dellivery.ndr.domain.entity.MessageTemplate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface MessageTemplateRepository extends JpaRepository<MessageTemplate, Short> {
    Optional<MessageTemplate> findByTemplateKey(String templateKey);
}
