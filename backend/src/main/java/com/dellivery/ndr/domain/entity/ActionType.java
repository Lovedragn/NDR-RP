package com.dellivery.ndr.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "action_types")
@Getter
@Setter
@NoArgsConstructor
public class ActionType {

    @Id
    @Column(name = "code", length = 48)
    private String code;

    public ActionType(String code) {
        this.code = code;
    }
}
