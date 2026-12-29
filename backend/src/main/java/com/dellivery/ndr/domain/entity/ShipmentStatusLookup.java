package com.dellivery.ndr.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "shipment_statuses")
public class ShipmentStatusLookup {

    @Id
    @Column(name = "code", length = 40)
    private String code;

    public ShipmentStatusLookup() {}

    public ShipmentStatusLookup(String code) {
        this.code = code;
    }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
}
