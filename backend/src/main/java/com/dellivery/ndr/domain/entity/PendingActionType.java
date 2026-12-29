package com.dellivery.ndr.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "pending_actions")
@Getter
@Setter
@NoArgsConstructor
public class PendingActionType {

    @Id
    @Column(name = "code", length = 40)
    private String code;

    public PendingActionType(String code) {
        this.code = code;
    }
}
