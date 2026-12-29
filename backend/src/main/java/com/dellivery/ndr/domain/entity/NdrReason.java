package com.dellivery.ndr.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "ndr_reasons")
public class NdrReason {

    @Id
    @Column(name = "code", length = 64)
    private String code;

    @Column(name = "label", nullable = false, length = 128)
    private String label;

    public NdrReason() {}

    public NdrReason(String code, String label) {
        this.code = code;
        this.label = label;
    }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }
}
