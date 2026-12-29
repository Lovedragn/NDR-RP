package com.dellivery.ndr.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "ndr_reasons")
@Getter
@Setter
@NoArgsConstructor
public class NdrReason {

    @Id
    @Column(name = "code", length = 64)
    private String code;

    @Column(name = "label", nullable = false, length = 128)
    private String label;

    public NdrReason(String code, String label) {
        this.code = code;
        this.label = label;
    }
}
