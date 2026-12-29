package com.dellivery.ndr.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "conversation_statuses")
public class ConversationStatusLookup {

    @Id
    @Column(name = "code", length = 40)
    private String code;

    public ConversationStatusLookup() {}

    public ConversationStatusLookup(String code) {
        this.code = code;
    }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
}
