package com.dellivery.ndr.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "brand_configs")
public class BrandConfig {

    @Id
    @Column(name = "brand_code", length = 64)
    private String brandCode;

    @Column(name = "brand_name", nullable = false, length = 128)
    private String brandName;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public BrandConfig() {}

    public BrandConfig(String brandCode, String brandName) {
        this.brandCode = brandCode;
        this.brandName = brandName;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    public BrandConfig(String brandCode, String brandName, String defaultLanguage, String supportLabel) {
        this(brandCode, brandName);
    }

    public String getBrandCode() { return brandCode; }
    public void setBrandCode(String brandCode) { this.brandCode = brandCode; }
    public String getBrandName() { return brandName; }
    public void setBrandName(String brandName) { this.brandName = brandName; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
