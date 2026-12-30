package com.erez.shortener.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "blocked_domains")
public class BlockedDomain {

    @Id
    @Column(length = 253)
    private String domain;

    protected BlockedDomain() {} // For JPA.

    public BlockedDomain(String domain) {
        this.domain = domain;
    }

    public String getDomain() {
        return domain;
    }
}
