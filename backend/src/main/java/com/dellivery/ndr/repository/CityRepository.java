package com.dellivery.ndr.repository;

import com.dellivery.ndr.domain.entity.City;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface CityRepository extends JpaRepository<City, String> {
    default Optional<City> findByNameIgnoreCase(String name) {
        return name == null ? Optional.empty() : findById(name);
    }
}
