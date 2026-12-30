package com.ayman.inventorymanagementsystem.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "regional_settings", schema = "public")
public class RegionalSettings {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private Short id;

    @Enumerated(EnumType.STRING)
    @Column(name = "language", nullable = false, length = 8)
    private Language language;

    public RegionalSettings() {
    }

    public RegionalSettings(Short id, Language language) {
        this.id = id;
        this.language = language;
    }

    public Short getId() {
        return id;
    }

    public Language getLanguage() {
        return language;
    }
}
