package com.dellivery.ndr.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "ai_models")
@Getter
@Setter
@NoArgsConstructor
public class AiModel {

    @Id
    @Column(name = "model_name", length = 64)
    private String modelName;

    public AiModel(String modelName) {
        this.modelName = modelName;
    }
}
