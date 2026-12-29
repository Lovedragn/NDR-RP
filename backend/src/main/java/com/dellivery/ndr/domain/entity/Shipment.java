package com.dellivery.ndr.domain.entity;

import com.dellivery.ndr.domain.LanguageSupport;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "shipments")
@Getter
@Setter
@NoArgsConstructor
public class Shipment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "awb", nullable = false, unique = true, length = 64)
    private String awb;

    @Column(name = "brand_name", nullable = false, length = 128)
    private String brandName;

    @Column(name = "customer_name", length = 160)
    private String customerName;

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

    @Column(name = "status", nullable = false, length = 40)
    private String status = "NDR_OPEN";

    @Column(name = "last_ndr_event_id", length = 128)
    private String lastNdrEventId;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public String getPreferredLanguageLabel() { return LanguageSupport.label(preferredLanguage); }

    public void setPreferredLanguage(String preferredLanguage) {
        this.preferredLanguage = LanguageSupport.normalize(preferredLanguage);
    }

    public boolean isOptedOut() { return "OPTED_OUT".equals(status); }

    public void setOptedOut(boolean optedOut) {
        if (optedOut) {
            this.status = "OPTED_OUT";
        } else if ("OPTED_OUT".equals(this.status)) {
            this.status = "NDR_OPEN";
        }
    }
}
