package com.erez.shortener.model;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Entity
@Table(name = "click_stats")
public class ClickStats {

    @EmbeddedId
    private ClickKey id;

    @Column(nullable = false)
    private long clicks;

    protected ClickStats() {} // For JPA.
}
