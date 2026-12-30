package com.erez.shortener.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import org.hibernate.annotations.Generated;

@Entity
@Table(name = "urls")
public class ShortUrl {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, updatable = false, length = 32)
    private String code;

    @Column(nullable = false, length = 2048)
    private String longUrl;

    @Column(nullable = false, updatable = false)
    private Long userId;

    @Column(updatable = false)
    private Long counterValue;

    @Generated
    @Column(insertable = false, updatable = false)
    private Instant createdAt;

    private Instant expiresAt;

    private Instant suspendedAt;

    @Version
    private long version;

    protected ShortUrl() {} // For JPA.

    public ShortUrl(String code, String longUrl, Long userId, Long counterValue, Instant expiresAt) {
        this.code = code;
        this.longUrl = longUrl;
        this.userId = userId;
        this.counterValue = counterValue;
        this.expiresAt = expiresAt;
    }

    public void change(String longUrl, Instant expiresAt) {
        this.longUrl = longUrl;
        this.expiresAt = expiresAt;
    }

    public void suspend(Instant now) {
        if (suspendedAt == null) {
            suspendedAt = now;
        }
    }

    public void restore() {
        suspendedAt = null;
    }

    public Long getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public String getLongUrl() {
        return longUrl;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public boolean isSuspended() {
        return suspendedAt != null;
    }

    public long getVersion() {
        return version;
    }
}
