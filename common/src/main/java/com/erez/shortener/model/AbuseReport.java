package com.erez.shortener.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.Generated;

@Entity
@Table(name = "abuse_reports")
public class AbuseReport {

    public enum Reason { PHISHING, MALWARE, SPAM, OTHER }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long urlId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Reason reason;

    @Column(length = 500)
    private String details;

    @Generated
    @Column(insertable = false, updatable = false)
    private Instant createdAt;

    protected AbuseReport() {} // For JPA.

    public AbuseReport(Long urlId, Reason reason, String details) {
        this.urlId = urlId;
        this.reason = reason;
        this.details = details;
    }

    public Long getUrlId() {
        return urlId;
    }

    public Reason getReason() {
        return reason;
    }

    public String getDetails() {
        return details;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
