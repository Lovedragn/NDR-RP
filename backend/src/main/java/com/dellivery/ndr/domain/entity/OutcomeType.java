package com.dellivery.ndr.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "outcome_types")
public class OutcomeType {

    @Id
    @Column(name = "code", length = 48)
    private String code;

    public OutcomeType() {}

    public OutcomeType(String code) {
        this.code = code;
    }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
}
