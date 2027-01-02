package com.dellivery.ndr.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "escalation_reasons")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class EscalationReason {

    @Id
    @Column(name = "code", length = 128)
    private String code;
}
