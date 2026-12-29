package com.dellivery.ndr.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "message_templates")
public class MessageTemplate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Short id;

    @Column(name = "template_key", nullable = false, unique = true, length = 80)
    private String templateKey;

    public MessageTemplate() {}

    public MessageTemplate(String templateKey) {
        this.templateKey = templateKey;
    }

    public Short getId() { return id; }
    public void setId(Short id) { this.id = id; }
    public String getTemplateKey() { return templateKey; }
    public void setTemplateKey(String templateKey) { this.templateKey = templateKey; }
}
