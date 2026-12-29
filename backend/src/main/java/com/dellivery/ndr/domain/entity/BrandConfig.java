package com.dellivery.ndr.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;

@Entity
@Table(name = "brand_configs")
@Getter
@Setter
@NoArgsConstructor
public class BrandConfig {

    @Id
    @Column(name = "brand_name", length = 128)
    private String brandName;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public BrandConfig(String brandName) {
        this.brandName = brandName;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    public BrandConfig(String brandName, String defaultLanguage, String supportLabel) {
        this(brandName);
    }
}
