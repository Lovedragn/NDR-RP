package com.dellivery.ndr.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "escalation_reasons")
@Getter
@Setter
@NoArgsConstructor
public class EscalationReason {

    @Id
    @Column(name = "code", length = 128)
    private String code;

    public EscalationReason(String code) {
        this.code = code;
    }
}
