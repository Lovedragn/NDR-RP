package com.dellivery.ndr.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "queue_statuses")
public class QueueStatus {

    @Id
    @Column(name = "code", length = 24)
    private String code;

    public QueueStatus() {}

    public QueueStatus(String code) {
        this.code = code;
    }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
}
