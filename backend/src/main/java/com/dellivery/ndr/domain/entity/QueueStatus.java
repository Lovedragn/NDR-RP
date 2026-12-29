package com.dellivery.ndr.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "queue_statuses")
@Getter
@Setter
@NoArgsConstructor
public class QueueStatus {

    @Id
    @Column(name = "code", length = 24)
    private String code;

    public QueueStatus(String code) {
        this.code = code;
    }
}
