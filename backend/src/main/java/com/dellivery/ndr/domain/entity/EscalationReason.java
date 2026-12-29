package com.dellivery.ndr.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "escalation_reasons")
public class EscalationReason {

    @Id
    @Column(name = "code", length = 128)
    private String code;

    public EscalationReason() {}

    public EscalationReason(String code) {
        this.code = code;
    }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
}
