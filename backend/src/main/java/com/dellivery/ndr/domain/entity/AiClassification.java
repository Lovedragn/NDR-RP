package com.dellivery.ndr.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "ai_classifications")
public class AiClassification {

    @Id
    @Column(name = "code", length = 64)
    private String code;

    public AiClassification() {}

    public AiClassification(String code) {
        this.code = code;
    }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
}
