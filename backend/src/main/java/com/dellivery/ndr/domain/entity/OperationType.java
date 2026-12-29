package com.dellivery.ndr.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "operation_types")
@Getter
@Setter
@NoArgsConstructor
public class OperationType {

    @Id
    @Column(name = "code", length = 64)
    private String code;

    public OperationType(String code) {
        this.code = code;
    }
}
