package com.dellivery.ndr.domain.entity;

import com.dellivery.ndr.domain.LanguageSupport;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "shipments")
public class Shipment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "awb", nullable = false, unique = true, length = 64)
    private String awb;

    @Column(name = "brand_code", nullable = false, length = 64)
    private String brandCode;

    @Column(name = "brand_name", nullable = false, length = 128)
    private String brandName;

    @Column(name = "customer_name", length = 160)
    private String customerName;

    @Column(name = "customer_phone_hash", length = 128)
    private String customerPhoneHash;

    @Column(name = "customer_phone_masked", length = 32)
    private String customerPhoneMasked;

    @Column(name = "preferred_language", nullable = false, length = 16)
    private String preferredLanguage = "en";

    @Column(name = "payment_mode", nullable = false, length = 24)
    private String paymentMode = "COD";

    @Column(name = "cod_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal codAmount = BigDecimal.ZERO;

    @Column(name = "attempt_no", nullable = false)
    private int attemptNo = 1;

    @Column(name = "reason_code", nullable = false, length = 64)
    private String reasonCode;

    @Column(name = "courier_remark", length = 255)
    private String courierRemark;

    @Column(name = "pincode", length = 16)
    private String pincode;

    @Column(name = "city", length = 100)
    private String city;

    @Column(name = "state", length = 100)
    private String state;

    @Column(name = "opted_out", nullable = false)
    private boolean optedOut = false;

    @Column(name = "status", nullable = false, length = 40)
    private String status = "NDR_OPEN";

    @Column(name = "last_ndr_event_id", length = 128)
    private String lastNdrEventId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public Shipment() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getAwb() { return awb; }
    public void setAwb(String awb) { this.awb = awb; }
    public String getBrandCode() { return brandCode; }
    public void setBrandCode(String brandCode) { this.brandCode = brandCode; }
    public String getBrandName() { return brandName; }
    public void setBrandName(String brandName) { this.brandName = brandName; }
    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }
    public String getCustomerPhoneHash() { return customerPhoneHash; }
    public void setCustomerPhoneHash(String customerPhoneHash) { this.customerPhoneHash = customerPhoneHash; }
    public String getCustomerPhoneMasked() { return customerPhoneMasked; }
    public void setCustomerPhoneMasked(String customerPhoneMasked) { this.customerPhoneMasked = customerPhoneMasked; }
    public String getPreferredLanguage() { return preferredLanguage; }
    public String getPreferredLanguageLabel() { return LanguageSupport.label(preferredLanguage); }
    public void setPreferredLanguage(String preferredLanguage) { this.preferredLanguage = LanguageSupport.normalize(preferredLanguage); }
    public String getPaymentMode() { return paymentMode; }
    public void setPaymentMode(String paymentMode) { this.paymentMode = paymentMode; }
    public BigDecimal getCodAmount() { return codAmount; }
    public void setCodAmount(BigDecimal codAmount) { this.codAmount = codAmount; }
    public int getAttemptNo() { return attemptNo; }
    public void setAttemptNo(int attemptNo) { this.attemptNo = attemptNo; }
    public String getReasonCode() { return reasonCode; }
    public void setReasonCode(String reasonCode) { this.reasonCode = reasonCode; }
    public String getCourierRemark() { return courierRemark; }
    public void setCourierRemark(String courierRemark) { this.courierRemark = courierRemark; }
    public String getPincode() { return pincode; }
    public void setPincode(String pincode) { this.pincode = pincode; }
    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }
    public String getState() { return state; }
    public void setState(String state) { this.state = state; }
    public boolean isOptedOut() { return optedOut; }
    public void setOptedOut(boolean optedOut) { this.optedOut = optedOut; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getLastNdrEventId() { return lastNdrEventId; }
    public void setLastNdrEventId(String lastNdrEventId) { this.lastNdrEventId = lastNdrEventId; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
