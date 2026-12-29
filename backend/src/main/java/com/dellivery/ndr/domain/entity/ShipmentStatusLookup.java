package com.dellivery.ndr.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "shipment_statuses")
@Getter
@Setter
@NoArgsConstructor
public class ShipmentStatusLookup {

    @Id
    @Column(name = "code", length = 40)
    private String code;

    public ShipmentStatusLookup(String code) {
        this.code = code;
    }
}
