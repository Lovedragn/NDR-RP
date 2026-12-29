package com.dellivery.ndr.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;

@Entity
@Table(name = "user_preferences")
@Getter
@Setter
@NoArgsConstructor
public class UserPreference {

    @Id
    @Column(name = "user_email", length = 160)
    private String userEmail;

    @Column(name = "country", nullable = false, length = 8)
    private String country = "IN";

    @Column(name = "currency", nullable = false, length = 8)
    private String currency = "INR";

    @Column(name = "show_routing_inspector", nullable = false)
    private boolean showRoutingInspector = true;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public UserPreference(String userEmail, String country, String currency, boolean showRoutingInspector) {
        this.userEmail = userEmail;
        this.country = country;
        this.currency = currency;
        this.showRoutingInspector = showRoutingInspector;
        this.updatedAt = Instant.now();
    }
}
