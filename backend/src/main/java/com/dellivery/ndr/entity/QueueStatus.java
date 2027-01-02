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
@Table(name = "queue_statuses")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class QueueStatus {

    @Id
    @Column(name = "code", length = 24)
    private String code;
}
