package com.dellivery.ndr.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "ai_models")
public class AiModel {

    @Id
    @Column(name = "model_name", length = 64)
    private String modelName;

    public AiModel() {}

    public AiModel(String modelName) {
        this.modelName = modelName;
    }

    public String getModelName() { return modelName; }
    public void setModelName(String modelName) { this.modelName = modelName; }
}
