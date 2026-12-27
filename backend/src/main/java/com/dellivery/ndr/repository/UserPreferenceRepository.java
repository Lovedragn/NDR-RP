package com.dellivery.ndr.repository;

import com.dellivery.ndr.domain.entity.UserPreference;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserPreferenceRepository extends JpaRepository<UserPreference, String> {
}
