package com.dellivery.ndr.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "user_preferences")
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

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public UserPreference() {}

    public UserPreference(String userEmail, String country, String currency, boolean showRoutingInspector) {
        this.userEmail = userEmail;
        this.country = country;
        this.currency = currency;
        this.showRoutingInspector = showRoutingInspector;
        this.updatedAt = Instant.now();
    }

    public String getUserEmail() { return userEmail; }
    public void setUserEmail(String userEmail) { this.userEmail = userEmail; }
    public String getCountry() { return country; }
    public void setCountry(String country) { this.country = country; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public boolean isShowRoutingInspector() { return showRoutingInspector; }
    public void setShowRoutingInspector(boolean showRoutingInspector) { this.showRoutingInspector = showRoutingInspector; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
