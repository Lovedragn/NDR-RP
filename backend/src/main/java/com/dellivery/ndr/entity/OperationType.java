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
@Table(name = "operation_types")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class OperationType {

    @Id
    @Column(name = "code", length = 64)
    private String code;
}
