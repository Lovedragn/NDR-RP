package com.dellivery.ndr.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "languages")
@Getter
@Setter
@NoArgsConstructor
public class Language {

    @Id
    @Column(name = "code", length = 16)
    private String code;

    @Column(name = "label", nullable = false, length = 64)
    private String label;

    public Language(String code, String label) {
        this.code = code;
        this.label = label;
    }
}
