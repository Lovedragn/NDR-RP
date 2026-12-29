package com.dellivery.ndr.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "ai_classifications")
@Getter
@Setter
@NoArgsConstructor
public class AiClassification {

    @Id
    @Column(name = "code", length = 64)
    private String code;

    public AiClassification(String code) {
        this.code = code;
    }
}
