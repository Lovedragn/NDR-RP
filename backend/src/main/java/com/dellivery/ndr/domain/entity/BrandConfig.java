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

    @Column(name = "default_language", nullable = false, length = 16)
    private String defaultLanguage = "en";

    @Column(name = "max_attempts", nullable = false)
    private int maxAttempts = 5;

    @Column(name = "allow_prepaid_switch", nullable = false)
    private boolean allowPrepaidSwitch = true;

    @Column(name = "allow_address_change", nullable = false)
    private boolean allowAddressChange = true;

    @Column(name = "sla_reminder_minutes", nullable = false)
    private int slaReminderMinutes = 240;

    @Column(name = "sla_escalation_minutes", nullable = false)
    private int slaEscalationMinutes = 720;

    @Column(name = "support_label", nullable = false, length = 128)
    private String supportLabel = "Support Team";

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public BrandConfig() {}

    public BrandConfig(String brandCode, String brandName, String defaultLanguage, String supportLabel) {
        this.brandCode = brandCode;
        this.brandName = brandName;
        this.defaultLanguage = defaultLanguage;
        this.supportLabel = supportLabel;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    public String getBrandCode() { return brandCode; }
    public void setBrandCode(String brandCode) { this.brandCode = brandCode; }
    public String getBrandName() { return brandName; }
    public void setBrandName(String brandName) { this.brandName = brandName; }
    public String getDefaultLanguage() { return defaultLanguage; }
    public void setDefaultLanguage(String defaultLanguage) { this.defaultLanguage = defaultLanguage; }
    public int getMaxAttempts() { return maxAttempts; }
    public void setMaxAttempts(int maxAttempts) { this.maxAttempts = maxAttempts; }
    public boolean isAllowPrepaidSwitch() { return allowPrepaidSwitch; }
    public void setAllowPrepaidSwitch(boolean allowPrepaidSwitch) { this.allowPrepaidSwitch = allowPrepaidSwitch; }
    public boolean isAllowAddressChange() { return allowAddressChange; }
    public void setAllowAddressChange(boolean allowAddressChange) { this.allowAddressChange = allowAddressChange; }
    public int getSlaReminderMinutes() { return slaReminderMinutes; }
    public void setSlaReminderMinutes(int slaReminderMinutes) { this.slaReminderMinutes = slaReminderMinutes; }
    public int getSlaEscalationMinutes() { return slaEscalationMinutes; }
    public void setSlaEscalationMinutes(int slaEscalationMinutes) { this.slaEscalationMinutes = slaEscalationMinutes; }
    public String getSupportLabel() { return supportLabel; }
    public void setSupportLabel(String supportLabel) { this.supportLabel = supportLabel; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
